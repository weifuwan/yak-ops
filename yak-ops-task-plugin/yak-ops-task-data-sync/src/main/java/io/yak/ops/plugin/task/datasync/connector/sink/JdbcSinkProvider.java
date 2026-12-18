package io.yak.ops.plugin.task.datasync.connector.sink;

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

/** JDBC sink adapter backed by the existing Yak Ops datasource plugin. */
public final class JdbcSinkProvider implements SinkProvider {

    @Override
    public boolean supportsSchemaPath() {
        return true;
    }

    @Override
    public boolean supportsSchemaPath(DbType type) {
        return type == DbType.POSTGRESQL;
    }

    @Override
    public DbType getDbType() {
        return DbType.MYSQL;
    }

    @Override
    public String getConnectorType() {
        return "jdbc";
    }

    @Override
    public boolean supports(DbType type, String connectorType) {
        return "jdbc".equalsIgnoreCase(connectorType)
                && (type == DbType.MYSQL || type == DbType.POSTGRESQL);
    }

    private static final List<ConnectorOption> OPTIONS = List.of(
            ConnectorOption.builder("connect.timeout", "连接超时时间")
                    .type(ConnectorOptionType.STRING).defaultValue("30s").placeholder("例如 30s")
                    .group("connection", "连接管理").description("连接目标数据库的最大等待时间。").build(),
            ConnectorOption.builder("connect.max-retries", "连接重试次数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(3).min(0)
                    .group("connection", "连接管理").description("数据库连接失败后的重试次数。").build(),
            ConnectorOption.builder("connection.pool.size", "连接池大小")
                    .type(ConnectorOptionType.INTEGER).defaultValue(20).min(1)
                    .group("connection", "连接管理").description("建表和元数据查询的连接池上限。每个写入子任务独立使用一条写入连接。").build(),
            ConnectorOption.builder("write.batch.interval.ms", "批量写入间隔")
                    .type(ConnectorOptionType.INTEGER).defaultValue(1000).min(0).suffix("ms")
                    .group("write", "写入策略").description("定时提交一批数据的间隔，0 表示关闭定时刷新。").build(),
            ConnectorOption.builder("write.batch.size", "单批写入条数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(5000).min(1)
                    .group("write", "写入策略").description("每批最多写入的记录数。").build(),
            ConnectorOption.builder("write.max-open-tables", "最大打开表数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(32).min(1)
                    .group("write", "写入策略").description("每个写入子任务缓存的表数量上限，超出时先提交并关闭最久未使用的表。").build(),
            ConnectorOption.builder("write.max.retries", "写入重试次数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(3).min(0)
                    .group("write", "写入策略").description("数据写入失败后的重试次数。").build()
    );

    @Override
    public List<ConnectorOption> getOptions() { return OPTIONS; }

    @Override
    public List<String> getCustomOptionPrefixes() { return List.of("jdbc.properties."); }

    @Override
    public Map<String, String> connectionOptions(DataSourceParameters sink) {
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(sink.getType());
        if (processor == null) {
            throw new IllegalStateException(
                    "Datasource plugin is not installed for JDBC sink: " + sink.getType());
        }
        ConnectionParam decoded = processor.createConnectionParams(sink.getConnectionParams());
        if (!(decoded instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException("JDBC sink returned unsupported connection parameters");
        }
        BaseConnectionParam params = (BaseConnectionParam) decoded;
        Map<String, String> options = new LinkedHashMap<>();
        options.put("url", processor.getJdbcUrl(decoded));
        options.put("driver-class-name", sink.getType() == DbType.POSTGRESQL
                ? "org.postgresql.Driver"
                : "com.mysql.cj.jdbc.Driver");
        options.put("username", params.getUser());
        options.put("password", PasswordUtils.decodePassword(params.getPassword()));
        return options;
    }
}
