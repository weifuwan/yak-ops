package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.plugin.task.datasync.pipeline.common.SourceType;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOptionType;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MySQL CDC connection adaptation, leaving table selection to the native PipelineDef. */
public class MySqlCdcSourceProvider implements SourceProvider {

    @Override
    public DbType getDbType() {
        return DbType.MYSQL;
    }

    @Override
    public String getLabel() {
        return "MySQL CDC";
    }

    @Override
    public SourceType getSourceType() {
        return SourceType.CDC_WITH_CHUNK_KEY;
    }

    @Override
    public String getConnectorType() {
        return "mysql";
    }

    private static final List<ConnectorOption> OPTIONS = List.of(
            ConnectorOption.builder("scan.incremental.snapshot.chunk.size", "快照分片大小")
                    .type(ConnectorOptionType.INTEGER).defaultValue(8096).min(2)
                    .group("snapshot", "快照读取").description("每个快照分片读取的记录数。").build(),
            ConnectorOption.builder("scan.snapshot.fetch.size", "单次读取条数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(1024).min(2)
                    .group("snapshot", "快照读取").description("每次从数据库读取的记录数。").build(),
            ConnectorOption.builder("connect.timeout", "连接超时时间")
                    .type(ConnectorOptionType.STRING).defaultValue("30s").placeholder("例如 30s")
                    .group("connection", "连接管理").description("连接数据库的最大等待时间。").build(),
            ConnectorOption.builder("connect.max-retries", "连接重试次数")
                    .type(ConnectorOptionType.INTEGER).defaultValue(3).min(1)
                    .group("connection", "连接管理").description("数据库连接失败后的重试次数。").build(),
            ConnectorOption.builder("connection.pool.size", "连接池大小")
                    .type(ConnectorOptionType.INTEGER).defaultValue(20).min(2)
                    .group("connection", "连接管理").description("读取数据使用的数据库连接数。").build(),
            ConnectorOption.builder("heartbeat.interval", "心跳间隔")
                    .type(ConnectorOptionType.STRING).defaultValue("30s").placeholder("例如 30s")
                    .group("incremental", "增量同步").description("Binlog 心跳发送间隔。").build(),
            ConnectorOption.builder("include-comments.enabled", "同步注释")
                    .type(ConnectorOptionType.BOOLEAN).defaultValue(false)
                    .group("schema", "类型与元数据").description("同步表和字段注释。").build(),
            ConnectorOption.builder("treat-tinyint1-as-boolean.enabled", "TINYINT(1) 转布尔值")
                    .type(ConnectorOptionType.BOOLEAN).defaultValue(true)
                    .group("schema", "类型与元数据").description("将 TINYINT(1) 按布尔值处理。").build()
    );

    @Override
    public List<ConnectorOption> getOptions() { return OPTIONS; }

    @Override
    public List<String> getCustomOptionPrefixes() {
        return List.of("jdbc.properties.", "debezium.");
    }

    @Override
    public Map<String, String> connectionOptions(DataSourceParameters source, long taskInstanceId, int parallelism) {
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(source.getType());
        if (processor == null) {
            throw new IllegalStateException(getDbType() + " datasource plugin is not installed");
        }
        ConnectionParam decoded = processor.createConnectionParams(source.getConnectionParams());
        if (!(decoded instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException(getDbType() + " datasource plugin returned unsupported connection parameters");
        }
        BaseConnectionParam params = (BaseConnectionParam) decoded;
        validateConnectionParams(params);
        String url = processor.getJdbcUrl(params);
        if (!url.startsWith(jdbcUrlPrefix())) {
            throw new IllegalArgumentException(getDbType() + " CDC source requires a " + jdbcUrlPrefix() + " URL");
        }
        URI uri = URI.create(url.substring("jdbc:".length()));
        if (uri.getHost() == null) {
            throw new IllegalArgumentException(getDbType() + " CDC source requires a single hostname");
        }
        Map<String, String> options = new LinkedHashMap<>();
        options.put("hostname", uri.getHost());
        options.put("port", String.valueOf(uri.getPort() < 0 ? defaultPort() : uri.getPort()));
        options.put("username", params.getUser());
        options.put("password", PasswordUtils.decodePassword(params.getPassword()));
        // Leave an extra server ID for the binlog reader. Cross-job uniqueness
        // requires a persistent lease when task instance IDs are reused.
        long base = 10000L + Math.floorMod(taskInstanceId, 10000000L) * 256L;
        options.put("server-id", base + "-" + (base + parallelism));
        return options;
    }

    protected String jdbcUrlPrefix() {
        return "jdbc:mysql://";
    }

    protected int defaultPort() {
        return 3306;
    }

    protected void validateConnectionParams(BaseConnectionParam params) {
    }
}
