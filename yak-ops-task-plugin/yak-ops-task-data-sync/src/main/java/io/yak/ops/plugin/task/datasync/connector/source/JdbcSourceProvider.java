package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOptionType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Generic bounded JDBC source connection provider for databases with implemented source dialects. */
public final class JdbcSourceProvider implements SourceProvider {

    /**
     * Keep this allowlist aligned with the database-specific JDBC source dialects registered by
     * yak-ops-connector-jdbc. A generic fallback dialect is not sufficient to advertise a database
     * as a supported offline source.
     */
    private static final Set<DbType> SUPPORTED_TYPES =
            Set.of(
                    DbType.MYSQL,
                    DbType.POSTGRESQL,
                    DbType.ORACLE);

    @Override
    public DbType getDbType() {
        // The registry uses supports() to resolve PostgreSQL and Oracle to this shared provider.
        return DbType.MYSQL;
    }

    @Override
    public String getLabel() {
        return "JDBC 离线";
    }

    @Override
    public Mode mode() { return Mode.OFFLINE; }

    @Override
    public String schemaPolicy() { return "optional"; }

    @Override
    public boolean requiresSchema(DbType type) { return type == DbType.POSTGRESQL; }

    @Override
    public String getConnectorType() {
        return "jdbc";
    }

    @Override
    public boolean supports(DbType type, String connectorType) {
        return "jdbc".equalsIgnoreCase(connectorType) && SUPPORTED_TYPES.contains(type);
    }

    private static final List<ConnectorOption> OPTIONS =
            List.of(
                    ConnectorOption.builder("scan.fetch-size", "JDBC 驱动抓取批次")
                            .type(ConnectorOptionType.INTEGER)
                            .defaultValue(1000)
                            .min(1)
                            .max(100000)
                            .group("read", "数据读取")
                            .description("JDBC Driver 每次从数据库获取的记录数。")
                            .build(),
                    ConnectorOption.builder("scan.batch-size", "Source 输出批次")
                            .type(ConnectorOptionType.INTEGER)
                            .defaultValue(1024)
                            .min(1)
                            .max(100000)
                            .group("read", "数据读取")
                            .description("每次向 Flink SourceReader 返回的记录数。")
                            .build(),
                    ConnectorOption.builder("scan.split-size", "读取分片大小")
                            .type(ConnectorOptionType.INTEGER)
                            .defaultValue(100000)
                            .min(1)
                            .max(10000000)
                            .group("read", "数据读取")
                            .description("每个读取分片的目标记录数。")
                            .build(),
                    ConnectorOption.builder("scan.query-timeout", "查询超时")
                            .type(ConnectorOptionType.INTEGER)
                            .defaultValue(0)
                            .min(0)
                            .max(86400)
                            .suffix("s")
                            .group("read", "数据读取")
                            .description("单次查询的超时时间，0 表示不限制。")
                            .build());

    @Override
    public Map<String, Object> getInitialOptions() {
        Map<String, Object> defaults = new LinkedHashMap<>();
        for (ConnectorOption option : OPTIONS) {
            if ("scan.fetch-size".equals(option.getKey()) || "scan.split-size".equals(option.getKey())) {
                defaults.put(option.getKey(), option.getDefaultValue());
            }
        }
        return defaults;
    }

    @Override
    public List<ConnectorOption> getOptions() { return OPTIONS; }

    @Override
    public Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism) {
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(source.getType());
        if (processor == null) {
            throw new IllegalStateException(
                    "Datasource plugin is not installed for " + source.getType());
        }
        ConnectionParam decoded = processor.createConnectionParams(source.getConnectionParams());
        if (!(decoded instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException(
                    "JDBC source requires standard JDBC connection parameters");
        }
        BaseConnectionParam params = (BaseConnectionParam) decoded;
        String driverName = processor.getDatasourceDriver();
        if (driverName == null || driverName.trim().isEmpty()) {
            driverName = params.getDriverClassName();
        }
        if (driverName == null || driverName.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Datasource plugin does not provide a JDBC driver class");
        }

        Map<String, String> options = new LinkedHashMap<>();
        options.put("url", processor.getJdbcUrl(decoded));
        options.put("driver-name", driverName);
        options.put("username", params.getUser() == null ? "" : params.getUser());
        options.put("password", PasswordUtils.decodePassword(params.getPassword()));
        return options;
    }
}
