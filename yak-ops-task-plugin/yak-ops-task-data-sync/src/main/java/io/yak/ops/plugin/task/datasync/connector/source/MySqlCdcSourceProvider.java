package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;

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
    public boolean supportsChunkKey() { return true; }

    @Override
    public String getConnectorType() {
        return "mysql";
    }

    private List<ConnectorOption> options;

    @Override
    public synchronized List<ConnectorOption> getOptions() {
        if (options == null) {
            options = exposedOptions(ConnectorOption.source(getConnectorType()));
        }
        return options;
    }

    private static List<ConnectorOption> exposedOptions(ConnectorOption.Catalog catalog) {
        return List.of(
                catalog.expose("scan.incremental.snapshot.chunk.size", "快照分片大小")
                        .group("snapshot", "快照读取").description("每个快照分片读取的记录数。").build(),
                catalog.expose("scan.snapshot.fetch.size", "单次读取条数")
                        .group("snapshot", "快照读取").description("每次从数据库读取的记录数。").build(),
                catalog.expose("connect.timeout", "连接超时时间").placeholder("例如 30s")
                        .group("connection", "连接管理").description("连接数据库的最大等待时间。").build(),
                catalog.expose("connect.max-retries", "连接重试次数")
                        .group("connection", "连接管理").description("数据库连接失败后的重试次数。").build(),
                catalog.expose("connection.pool.size", "连接池大小")
                        .group("connection", "连接管理").description("读取数据使用的数据库连接数。").build(),
                catalog.expose("heartbeat.interval", "心跳间隔").placeholder("例如 30s")
                        .group("incremental", "增量同步").description("Binlog 心跳发送间隔。").build(),
                catalog.expose("include-comments.enabled", "同步注释")
                        .group("schema", "类型与元数据").description("同步表和字段注释。").build(),
                catalog.expose("treat-tinyint1-as-boolean.enabled", "TINYINT(1) 转布尔值")
                        .group("schema", "类型与元数据").description("将 TINYINT(1) 按布尔值处理。").build()
        );
    }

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
