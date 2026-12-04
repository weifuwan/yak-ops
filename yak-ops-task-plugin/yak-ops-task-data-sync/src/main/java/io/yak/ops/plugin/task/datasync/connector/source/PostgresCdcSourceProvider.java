package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;

import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;

import lombok.extern.slf4j.Slf4j;

/** PostgreSQL CDC connection adaptation and logical replication slot lifecycle. */
@Slf4j
public final class PostgresCdcSourceProvider implements SourceProvider {

    private static final String JDBC_PREFIX = "jdbc:postgresql://";
    private static final String SLOT_PREFIX = "yak_ops_";

    @Override
    public DbType getDbType() {
        return DbType.POSTGRESQL;
    }

    @Override
    public String getConnectorType() {
        return "postgres";
    }

    @Override
    public Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism) {
        return connectionOptions(source, taskInstanceId, parallelism, taskInstanceId);
    }

    @Override
    public Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism, long logicalTaskId) {
        return connectionOptions(source, taskInstanceId, parallelism, logicalTaskId, null);
    }

    @Override
    public Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism,
            long logicalTaskId, String sourceDatabase) {
        DataSourceProcessor processor = processor(source);
        ConnectionParam decoded = processor.createConnectionParams(source.getConnectionParams());
        if (!(decoded instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC source requires standard JDBC connection parameters");
        }

        BaseConnectionParam params = (BaseConnectionParam) decoded;
        String jdbcUrl = processor.getJdbcUrl(params);
        if (jdbcUrl == null || !jdbcUrl.startsWith(JDBC_PREFIX)) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC source requires a jdbc:postgresql:// URL");
        }

        URI uri = URI.create(jdbcUrl.substring("jdbc:".length()));
        if (uri.getHost() == null || uri.getHost().trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC source requires a single database hostname");
        }
        if (uri.getRawAuthority() != null && uri.getRawAuthority().contains(",")) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC source does not support multi-host JDBC URLs");
        }

        Map<String, String> options = new LinkedHashMap<>();
        options.put("hostname", uri.getHost());
        options.put("port", String.valueOf(uri.getPort() < 0 ? 5432 : uri.getPort()));
        options.put("username", params.getUser() == null ? "" : params.getUser());
        options.put("password", PasswordUtils.decodePassword(params.getPassword()));
        String database = sourceDatabase == null || sourceDatabase.trim().isEmpty()
                ? databaseName(uri)
                : sourceDatabase.trim();
        options.put("decoding.plugin.name", "pgoutput");
        options.put("slot.name", slotName(logicalTaskId, database));
        // PostgreSQL Table IDs must retain database.schema.table so same-named
        // tables in different schemas remain distinct throughout routing and metrics.
        options.put("table-id.include-database", "true");
        return options;
    }

    @Override
    public void releaseResources(DataSourceParameters source, long logicalTaskId) {
        releaseResources(source, logicalTaskId, null);
    }

    @Override
    public void releaseResources(
            DataSourceParameters source, long logicalTaskId, String sourceDatabase) {
        if (logicalTaskId <= 0) {
            return;
        }
        DataSourceProcessor processor = processor(source);
        ConnectionParam connectionParam = processor.createConnectionParams(source.getConnectionParams());
        if (!(connectionParam instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC source requires standard JDBC connection parameters");
        }
        String jdbcUrl = processor.getJdbcUrl((BaseConnectionParam) connectionParam);
        URI uri = URI.create(jdbcUrl.substring("jdbc:".length()));
        String database = sourceDatabase == null || sourceDatabase.trim().isEmpty()
                ? databaseName(uri)
                : sourceDatabase.trim();
        String slotName = slotName(logicalTaskId, database);
        try (Connection connection = processor.getConnection(connectionParam)) {
            boolean active;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT active FROM pg_replication_slots WHERE slot_name = ?")) {
                statement.setString(1, slotName);
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return;
                    }
                    active = result.getBoolean(1);
                }
            }
            if (active) {
                log.warn("PostgreSQL replication slot is still active; leaving it untouched, slotName={}",
                        slotName);
                return;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT pg_drop_replication_slot(?)")) {
                statement.setString(1, slotName);
                statement.execute();
            }
            log.info("Released PostgreSQL replication slot, slotName={}", slotName);
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Failed to release PostgreSQL replication slot " + slotName, exception);
        }
    }

    static String slotName(long logicalTaskId, String database) {
        CRC32 checksum = new CRC32();
        checksum.update(
                (database == null ? "" : database)
                        .getBytes(StandardCharsets.UTF_8));
        String databaseKey = Long.toString(checksum.getValue(), 36);
        return logicalTaskId <= 0
                ? "yak_ops_preview_" + databaseKey
                : SLOT_PREFIX + logicalTaskId + "_" + databaseKey;
    }

    private static String databaseName(URI uri) {
        String path = uri == null ? null : uri.getPath();
        if (path == null || path.length() <= 1) {
            throw new IllegalArgumentException("PostgreSQL JDBC URL must include a database name");
        }
        String database = path.substring(1);
        int separator = database.indexOf('/');
        return separator < 0 ? database : database.substring(0, separator);
    }

    private static DataSourceProcessor processor(DataSourceParameters source) {
        if (source == null || source.getType() != DbType.POSTGRESQL) {
            throw new IllegalArgumentException("PostgreSQL CDC source requires a PostgreSQL datasource");
        }
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(source.getType());
        if (processor == null) {
            throw new IllegalStateException("PostgreSQL datasource plugin is not installed");
        }
        return processor;
    }
}
