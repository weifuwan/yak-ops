package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOptionType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Generic bounded JDBC source connection provider for the supported relational databases. */
public final class JdbcSourceProvider implements SourceProvider {

    private static final Set<DbType> SUPPORTED_TYPES =
            Set.of(
                    DbType.MYSQL,
                    DbType.POSTGRESQL,
                    DbType.ORACLE,
                    DbType.SQLSERVER,
                    DbType.DB2,
                    DbType.DAMENG,
                    DbType.OCEANBASE,
                    DbType.CLICKHOUSE,
                    DbType.STARROCKS,
                    DbType.DORIS);

    @Override
    public DbType getDbType() {
        // The registry uses supports() for the other JDBC-capable database types.
        return DbType.MYSQL;
    }

    @Override
    public String getConnectorType() {
        return "jdbc";
    }

    @Override
    public boolean supports(DbType type, String connectorType) {
        return "jdbc".equalsIgnoreCase(connectorType) && SUPPORTED_TYPES.contains(type);
    }

    private static final List<ConnectorOption> OPTIONS = List.of(
            ConnectorOption.builder("scan.fetch-size", "单次读取条数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(1000).min(1).max(100000)
                    .group("read", "数据读取").description("每次从来源数据库批量读取的记录数。").build(),
            ConnectorOption.builder("scan.split-size", "读取分片大小")
                    .type(ConnectorOptionType.INTEGER).defaultValue(100000).min(1).max(10000000)
                    .group("read", "数据读取").description("每个读取分片的目标记录数。").build()
    );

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
