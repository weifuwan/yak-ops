package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.cdc.common.data.DateData;
import org.apache.flink.cdc.common.data.DecimalData;
import org.apache.flink.cdc.common.data.GenericRecordData;
import org.apache.flink.cdc.common.data.TimeData;
import org.apache.flink.cdc.common.data.TimestampData;
import org.apache.flink.cdc.common.data.binary.BinaryStringData;
import org.apache.flink.cdc.common.event.CreateTableEvent;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypeRoot;
import org.apache.flink.cdc.common.types.DecimalType;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.connection.JdbcSourceConnectionFactory;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialectResolver;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;
import org.apache.flink.connector.base.source.reader.RecordsWithSplitIds;
import org.apache.flink.connector.base.source.reader.splitreader.SplitReader;
import org.apache.flink.connector.base.source.reader.splitreader.SplitsAddition;
import org.apache.flink.connector.base.source.reader.splitreader.SplitsChange;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.sql.Blob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Timestamp;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Executes one JDBC split at a time and returns bounded batches to Flink's split fetcher. */
public final class JdbcSplitReader implements SplitReader<JdbcRecord, JdbcSourceSplit> {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcSplitReader.class);

    private static final int CONNECTION_CHECK_TIMEOUT_SECONDS = 5;

    private final JdbcSourceConfig config;
    private final Queue<JdbcSourceSplit> pendingSplits = new ArrayDeque<>();

    private JdbcSourceSplit currentSplit;
    private volatile Connection connection;
    private JdbcSourceDialect dialect;
    private volatile PreparedStatement statement;
    private ResultSet resultSet;
    private boolean cursorTransaction;
    private boolean schemaEmitted;
    private long currentSplitReadRows;
    private int keyIndex = -1;
    private volatile boolean closed;
    private volatile boolean wakeupRequested;

    public JdbcSplitReader(JdbcSourceConfig config) {
        this.config = config;
    }

    @Override
    public RecordsWithSplitIds<JdbcRecord> fetch() throws IOException {
        if (closed) {
            return JdbcRecords.empty();
        }

        String activeSplitId = "unknown";
        try {
            if (currentSplit == null) {
                currentSplit = pendingSplits.poll();
                if (currentSplit == null) {
                    return JdbcRecords.empty();
                }
            }
            activeSplitId = currentSplit.splitId();
            if (resultSet == null) {
                openSplit(currentSplit);
            }

            List<JdbcRecord> records = new ArrayList<>(config.getBatchSize() + 1);
            if (!schemaEmitted) {
                records.add(new JdbcRecord(
                        new CreateTableEvent(currentSplit.getTableId(), currentSplit.getSchema()),
                        null,
                        currentSplit.getTableId()));
                schemaEmitted = true;
            }

            int batchRecords = 0;
            while (batchRecords < config.getBatchSize() && resultSet.next()) {
                GenericRecordData row = convert(resultSet, currentSplit.getSchema());
                BigDecimal lastReadValue =
                        keyIndex < 0 ? null : resultSet.getBigDecimal(keyIndex);
                records.add(
                        new JdbcRecord(
                                DataChangeEvent.insertEvent(currentSplit.getTableId(), row),
                                lastReadValue,
                                currentSplit.getTableId()));
                batchRecords++;
            }

            if (batchRecords > 0) {
                currentSplitReadRows += batchRecords;
                LOG.info(
                        "JDBC source split fetched rows, table={}, splitId={}, batchRows={}, totalSplitRows={}",
                        currentSplit.getTableId(),
                        currentSplit.splitId(),
                        batchRecords,
                        currentSplitReadRows);
            }
            if (!records.isEmpty()) {
                return JdbcRecords.forRecords(currentSplit.splitId(), records);
            }

            closeCurrentSplit(true);
            return JdbcRecords.finished(activeSplitId);
        } catch (Exception e) {
            String failedSplitId = activeSplitId;
            try {
                closeCurrentSplit(false);
            } catch (SQLException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            if (closed || wakeupRequested) {
                return JdbcRecords.empty();
            }
            throw new IOException("Failed to read JDBC split " + failedSplitId, e);
        }
    }

    private void openSplit(JdbcSourceSplit split) throws SQLException {
        currentSplitReadRows = 0L;
        if (connection == null || !isConnectionValid(connection)) {
            closeConnection();
            connection = JdbcSourceConnectionFactory.openConnection(config);
            dialect =
                    JdbcSourceDialectResolver.resolveFactory(connection.getMetaData())
                            .createDialect(connection.getMetaData());
        }
        cursorTransaction = dialect.useCursorTransaction();
        if (cursorTransaction) {
            connection.setAutoCommit(false);
        }
        String currentSchema = null;
        try {
            currentSchema = connection.getSchema();
        } catch (SQLException ignored) {
            // Drivers without schema support use the catalog/table form.
        }

        String columns =
                String.join(
                        ", ",
                        split.getSchema().getColumnNames().stream()
                                .map(dialect::quoteIdentifier)
                                .toArray(String[]::new));
        StringBuilder sql =
                new StringBuilder("SELECT ")
                        .append(columns)
                        .append(" FROM ")
                        .append(
                                dialect.qualifiedTable(
                                        split.getTableId(), connection.getCatalog(), currentSchema));

        List<BigDecimal> parameters = new ArrayList<>();
        List<String> predicates = new ArrayList<>();
        if (split.getSplitColumn() != null) {
            String key = dialect.quoteIdentifier(split.getSplitColumn());
            if (split.getLowerBound() != null) {
                predicates.add(key + " >= ?");
                parameters.add(split.getLowerBound());
            }
            if (split.getUpperBound() != null) {
                predicates.add(key + (split.isUpperInclusive() ? " <= ?" : " < ?"));
                parameters.add(split.getUpperBound());
            }
            if (split.getLastReadValue() != null) {
                predicates.add(key + " > ?");
                parameters.add(split.getLastReadValue());
            }
            if (!predicates.isEmpty()) {
                sql.append(" WHERE ").append(String.join(" AND ", predicates));
            }
            sql.append(" ORDER BY ").append(key);
        }

        statement =
                connection.prepareStatement(
                        sql.toString(),
                        ResultSet.TYPE_FORWARD_ONLY,
                        ResultSet.CONCUR_READ_ONLY);
        statement.setFetchSize(config.getFetchSize());
        if (config.getQueryTimeoutSeconds() > 0) {
            statement.setQueryTimeout(config.getQueryTimeoutSeconds());
        }
        for (int i = 0; i < parameters.size(); i++) {
            statement.setBigDecimal(i + 1, parameters.get(i));
        }
        LOG.info(
                "Opening JDBC source split, table={}, splitId={}, fetchSize={}, splitColumn={}, lowerBound={}, upperBound={}, lastReadValue={}, sql={}",
                split.getTableId(),
                split.splitId(),
                config.getFetchSize(),
                split.getSplitColumn(),
                split.getLowerBound(),
                split.getUpperBound(),
                split.getLastReadValue(),
                sql);
        resultSet = statement.executeQuery();
        LOG.info(
                "Opened JDBC source split, table={}, splitId={}",
                split.getTableId(),
                split.splitId());
        keyIndex =
                split.getSplitColumn() == null
                        ? -1
                        : split.getSchema().getColumnNames().indexOf(split.getSplitColumn()) + 1;
        if (split.getSplitColumn() != null && keyIndex < 1) {
            throw new SQLException(
                    "Split column does not exist in table schema: " + split.getSplitColumn());
        }
        schemaEmitted = false;
    }

    private boolean isConnectionValid(Connection candidate) {
        try {
            return !candidate.isClosed() && candidate.isValid(CONNECTION_CHECK_TIMEOUT_SECONDS);
        } catch (SQLFeatureNotSupportedException e) {
            try {
                return !candidate.isClosed();
            } catch (SQLException ignored) {
                return false;
            }
        } catch (SQLException e) {
            return false;
        }
    }

    private void closeConnection() {
        Connection activeConnection = connection;
        connection = null;
        dialect = null;
        if (activeConnection != null) {
            try {
                activeConnection.close();
            } catch (SQLException ignored) {
                // The connection is already unusable; the next split will establish a new one.
            }
        }
    }

    private void closeCurrentSplit(boolean commit) throws SQLException {
        JdbcSourceSplit finishedSplit = currentSplit;
        long splitReadRows = currentSplitReadRows;
        SQLException failure = null;
        if (resultSet != null) {
            try {
                resultSet.close();
            } catch (SQLException e) {
                failure = e;
            }
        }
        if (statement != null) {
            try {
                statement.close();
            } catch (SQLException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }

        Connection activeConnection = connection;
        if (activeConnection != null && cursorTransaction) {
            try {
                if (commit && failure == null) {
                    activeConnection.commit();
                } else {
                    activeConnection.rollback();
                }
            } catch (SQLException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (activeConnection != null && (!commit || failure != null)) {
            try {
                activeConnection.close();
            } catch (SQLException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
            connection = null;
            dialect = null;
        }

        if (finishedSplit != null) {
            if (commit && failure == null) {
                LOG.info(
                        "JDBC source split completed, table={}, splitId={}, readRows={}",
                        finishedSplit.getTableId(),
                        finishedSplit.splitId(),
                        splitReadRows);
            } else {
                LOG.warn(
                        "JDBC source split closed before successful completion, table={}, splitId={}, readRows={}, commitRequested={}",
                        finishedSplit.getTableId(),
                        finishedSplit.splitId(),
                        splitReadRows,
                        commit,
                        failure);
            }
        }

        resultSet = null;
        statement = null;
        currentSplit = null;
        currentSplitReadRows = 0L;
        cursorTransaction = false;
        schemaEmitted = false;
        keyIndex = -1;
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public void handleSplitsChanges(SplitsChange<JdbcSourceSplit> splitsChanges) {
        if (!(splitsChanges instanceof SplitsAddition)) {
            throw new UnsupportedOperationException(
                    "Unsupported JDBC split change: " + splitsChanges.getClass().getName());
        }
        pendingSplits.addAll(splitsChanges.splits());
    }

    @Override
    public void wakeUp() {
        wakeupRequested = true;
        PreparedStatement activeStatement = statement;
        if (activeStatement != null) {
            try {
                activeStatement.cancel();
            } catch (SQLException ignored) {
                // Closing the split reader will release the connection after the fetcher exits.
            }
        } else {
            Connection activeConnection = connection;
            if (activeConnection != null) {
                try {
                    activeConnection.close();
                } catch (SQLException ignored) {
                    // The fetcher will close the connection as part of split cleanup.
                }
            }
        }
    }

    @Override
    public void close() throws Exception {
        closed = true;
        pendingSplits.clear();
        closeCurrentSplit(false);
    }

    private static GenericRecordData convert(ResultSet resultSet, Schema schema)
            throws SQLException {
        GenericRecordData row = new GenericRecordData(schema.getColumnCount());
        for (int i = 0; i < schema.getColumnCount(); i++) {
            DataType columnType = schema.getColumnDataTypes().get(i);
            String columnName = schema.getColumnNames().get(i);
            try {
                if (columnType.getTypeRoot() == DataTypeRoot.CHAR
                        || columnType.getTypeRoot() == DataTypeRoot.VARCHAR) {
                    String value = resultSet.getString(i + 1);
                    row.setField(i, value == null ? null : BinaryStringData.fromString(value));
                    continue;
                }
                Object value = resultSet.getObject(i + 1);
                row.setField(i, value == null ? null : convertValue(value, columnType));
            } catch (SQLException | RuntimeException e) {
                throw new SQLException(
                        "Failed to convert JDBC column " + columnName + " to " + columnType, e);
            }
        }
        return row;
    }

    static Object convertValue(Object value, DataType type) throws SQLException {
        DataTypeRoot root = type.getTypeRoot();
        switch (root) {
            case BOOLEAN:
                if (value instanceof Boolean) {
                    return value;
                }
                if (value instanceof Number) {
                    return ((Number) value).intValue() != 0;
                }
                if (value instanceof byte[]) {
                    byte[] bytes = (byte[]) value;
                    return bytes.length > 0 && bytes[0] != 0;
                }
                return "1".equals(value.toString()) || Boolean.parseBoolean(value.toString());
            case TINYINT:
                return ((Number) value).byteValue();
            case SMALLINT:
                return ((Number) value).shortValue();
            case INTEGER:
                return ((Number) value).intValue();
            case BIGINT:
                return ((Number) value).longValue();
            case FLOAT:
                return ((Number) value).floatValue();
            case DOUBLE:
                return ((Number) value).doubleValue();
            case DECIMAL:
                DecimalType decimalType = (DecimalType) type;
                BigDecimal decimal =
                        value instanceof BigDecimal
                                ? (BigDecimal) value
                                : new BigDecimal(value.toString());
                DecimalData decimalData =
                        DecimalData.fromBigDecimal(
                                decimal, decimalType.getPrecision(), decimalType.getScale());
                if (decimalData == null) {
                    throw new SQLException("JDBC decimal exceeds declared precision");
                }
                return decimalData;
            case DATE:
                if (value instanceof Date) {
                    return DateData.fromLocalDate(((Date) value).toLocalDate());
                }
                if (value instanceof LocalDate) {
                    return DateData.fromLocalDate((LocalDate) value);
                }
                return DateData.fromIsoLocalDateString(value.toString());
            case TIME_WITHOUT_TIME_ZONE:
                if (value instanceof Time) {
                    return TimeData.fromLocalTime(((Time) value).toLocalTime());
                }
                if (value instanceof LocalTime) {
                    return TimeData.fromLocalTime((LocalTime) value);
                }
                return TimeData.fromIsoLocalTimeString(value.toString());
            case TIMESTAMP_WITHOUT_TIME_ZONE:
                if (value instanceof Timestamp) {
                    return TimestampData.fromLocalDateTime(((Timestamp) value).toLocalDateTime());
                }
                if (value instanceof Date) {
                    return TimestampData.fromLocalDateTime(((Date) value).toLocalDate().atStartOfDay());
                }
                if (value instanceof LocalDate) {
                    return TimestampData.fromLocalDateTime(((LocalDate) value).atStartOfDay());
                }
                if (value instanceof LocalDateTime) {
                    return TimestampData.fromLocalDateTime((LocalDateTime) value);
                }
                return TimestampData.fromLocalDateTime(
                        Timestamp.valueOf(value.toString()).toLocalDateTime());
            case BINARY:
            case VARBINARY:
                if (value instanceof byte[]) {
                    return value;
                }
                if (value instanceof ByteBuffer) {
                    ByteBuffer buffer = ((ByteBuffer) value).duplicate();
                    byte[] bytes = new byte[buffer.remaining()];
                    buffer.get(bytes);
                    return bytes;
                }
                if (value instanceof Blob) {
                    Blob blob = (Blob) value;
                    try {
                        long length = blob.length();
                        if (length > Integer.MAX_VALUE) {
                            throw new SQLException(
                                    "JDBC BLOB exceeds the maximum supported byte array size: " + length);
                        }
                        return blob.getBytes(1, (int) length);
                    } finally {
                        blob.free();
                    }
                }
                throw new SQLException(
                        "Unsupported JDBC binary value type: " + value.getClass().getName());
            default:
                if (value instanceof java.sql.Clob) {
                    java.sql.Clob clob = (java.sql.Clob) value;
                    try {
                        long length = clob.length();
                        if (length > Integer.MAX_VALUE) {
                            throw new SQLException(
                                    "JDBC CLOB exceeds the maximum supported string size: " + length);
                        }
                        return BinaryStringData.fromString(
                                clob.getSubString(1, (int) length));
                    } finally {
                        clob.free();
                    }
                }
                if (value instanceof java.sql.SQLXML) {
                    java.sql.SQLXML xml = (java.sql.SQLXML) value;
                    try {
                        return BinaryStringData.fromString(xml.getString());
                    } finally {
                        xml.free();
                    }
                }
                return BinaryStringData.fromString(value.toString());
        }
    }
}
