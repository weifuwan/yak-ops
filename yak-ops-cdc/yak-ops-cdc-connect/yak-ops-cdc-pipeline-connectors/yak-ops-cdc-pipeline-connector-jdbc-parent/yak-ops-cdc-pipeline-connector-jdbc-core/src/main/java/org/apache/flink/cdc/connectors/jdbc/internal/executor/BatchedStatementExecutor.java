package org.apache.flink.cdc.connectors.jdbc.internal.executor;

import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;
import org.apache.flink.connector.jdbc.internal.executor.JdbcBatchStatementExecutor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** Reduces changes by primary key before executing JDBC upserts and deletes. */
public class BatchedStatementExecutor implements JdbcBatchStatementExecutor<JdbcRowData> {

    private static final Logger LOG = LoggerFactory.getLogger(BatchedStatementExecutor.class);

    private final JdbcBatchStatementExecutor<JdbcRowData> upsertExecutor;
    private final JdbcBatchStatementExecutor<JdbcRowData> deleteExecutor;
    private final Function<JdbcRowData, JdbcRowData> keyExtractor;
    private final Map<JdbcRowData, JdbcRowData> reduceBuffer = new HashMap<>();

    private boolean batchPrepared;
    private boolean upsertsCompleted;
    private boolean deletesCompleted;

    public BatchedStatementExecutor(
            JdbcBatchStatementExecutor<JdbcRowData> upsertExecutor,
            JdbcBatchStatementExecutor<JdbcRowData> deleteExecutor,
            Function<JdbcRowData, JdbcRowData> keyExtractor) {
        this.upsertExecutor = upsertExecutor;
        this.deleteExecutor = deleteExecutor;
        this.keyExtractor = keyExtractor;
    }

    @Override
    public void prepareStatements(Connection connection) throws SQLException {
        upsertExecutor.prepareStatements(connection);
        try {
            deleteExecutor.prepareStatements(connection);
        } catch (SQLException failure) {
            try {
                upsertExecutor.closeStatements();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    @Override
    public void addToBatch(JdbcRowData record) {
        reduceBuffer.put(keyExtractor.apply(record), record);
    }

    @Override
    public void executeBatch() throws SQLException {
        if (reduceBuffer.isEmpty()) {
            return;
        }

        boolean timeBatch = LOG.isDebugEnabled();
        long start = timeBatch ? System.nanoTime() : 0L;
        if (!batchPrepared) {
            for (Map.Entry<JdbcRowData, JdbcRowData> entry : reduceBuffer.entrySet()) {
                JdbcRowData record = entry.getValue();
                switch (record.getRowKind()) {
                    case INSERT:
                    case UPDATE_AFTER:
                        upsertExecutor.addToBatch(record);
                        break;
                    case DELETE:
                    case UPDATE_BEFORE:
                        deleteExecutor.addToBatch(entry.getKey());
                        break;
                    default:
                        throw new UnsupportedOperationException(
                                "Unsupported JDBC row kind: " + record.getRowKind());
                }
            }
            batchPrepared = true;
        }

        // Flink JDBC retries executeBatch() on this executor after recreating the statements.
        // Keep successful stages complete so a later stage failure does not replay them.
        if (!upsertsCompleted) {
            upsertExecutor.executeBatch();
            upsertsCompleted = true;
        }
        if (!deletesCompleted) {
            deleteExecutor.executeBatch();
            deletesCompleted = true;
        }

        if (timeBatch) {
            LOG.debug(
                    "JDBC batch table={}, keys={}, durationUs={}",
                    reduceBuffer.values().iterator().next().getTableId(),
                    reduceBuffer.size(),
                    TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start));
        }
        reduceBuffer.clear();
        batchPrepared = false;
        upsertsCompleted = false;
        deletesCompleted = false;
    }

    @Override
    public void closeStatements() throws SQLException {
        SQLException failure = null;
        try {
            upsertExecutor.closeStatements();
        } catch (SQLException exception) {
            failure = exception;
        }
        try {
            deleteExecutor.closeStatements();
        } catch (SQLException exception) {
            if (failure == null) {
                failure = exception;
            } else if (failure != exception) {
                failure.addSuppressed(exception);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
