package io.yak.ops.plugin.task.datasync.connector.sink;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;

import org.apache.flink.cdc.common.configuration.ConfigOptions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/** Doris Pipeline Sink connection adapter backed by the Yak Ops Doris datasource. */
public final class DorisSinkProvider implements SinkProvider {

    private static final int DEFAULT_FE_HTTP_PORT = 8030;

    @Override
    public DbType getDbType() {
        return DbType.DORIS;
    }

    @Override
    public String getConnectorType() {
        return "doris";
    }

    private List<ConnectorOption> options;

    @Override
    public synchronized List<ConnectorOption> getOptions() {
        if (options == null) {
            options = exposedOptions(ConnectorOption.sink(getConnectorType()));
        }
        return options;
    }

    private static List<ConnectorOption> exposedOptions(ConnectorOption.Catalog catalog) {
        return List.of(
                catalog.expose("auto-redirect", "FE 自动重定向")
                        .group("connection", "连接设置")
                        .description("开启后由 FE 自动重定向 Stream Load 请求；关闭后使用 Connector 获取 BE 节点列表的方式。")
                        .build(),
                catalog.expose("sink.check-interval", "写入检查间隔").suffix("ms")
                        .group("write", "写入策略").description("检查写入异常的时间间隔。").build(),
                catalog.expose("sink.max-retries", "写入重试次数")
                        .group("write", "写入策略").description("写入失败后的最大重试次数。").build(),
                catalog.expose("sink.enable-delete", "启用删除")
                        .group("write", "写入策略").description("是否将删除事件同步到 Doris。").build(),
                catalog.expose("sink.enable-2pc", "启用两阶段提交")
                        .group("write", "写入策略").description("启用 Stream Load 两阶段提交。").build(),
                catalog.expose("sink.label-prefix", "Label 前缀")
                        .group("write", "写入策略").description("Stream Load Label 的自定义前缀。").build(),
                catalog.expose("sink.buffer-size", "缓冲区大小").suffix("bytes")
                        .group("write", "写入策略").description("缓存 Stream Load 数据的缓冲区大小。").build(),
                catalog.expose("sink.buffer-count", "缓冲区数量")
                        .group("write", "写入策略").description("用于缓存数据的缓冲区数量。").build(),
                catalog.expose("sink.buffer-flush.max-rows", "单批最大行数")
                        .group("write", "写入策略").description("每批刷新数据的最大记录数。").build(),
                catalog.expose("sink.buffer-flush.max-bytes", "单批最大字节数").suffix("bytes")
                        .group("write", "写入策略").description("每批刷新数据的最大字节数。").build(),
                catalog.expose("sink.buffer-flush.interval", "缓冲刷新间隔").placeholder("例如 10s")
                        .group("write", "写入策略").description("异步线程刷新缓冲区的时间间隔。").build(),
                catalog.expose("sink.flush.queue-size", "刷新队列长度")
                        .group("write", "写入策略").description("异步 Stream Load 刷新队列的长度。").build(),
                catalog.expose("sink.ignore.update-before", "忽略 UPDATE_BEFORE")
                        .group("write", "写入策略").description("忽略更新前镜像，采用 Upsert 语义。").build(),
                catalog.expose("sink.use-cache", "启用缓存")
                        .group("write", "写入策略").description("是否启用断点恢复使用的缓冲缓存。").build(),
                ConnectorOption.custom(ConfigOptions.key("table.create.properties.replication_num")
                        .intType().defaultValue(1).withBounds(1, null), "副本数")
                        .group("table-create", "目标表创建")
                        .description("自动建表时设置的副本数量。").build(),
                catalog.expose("charset-encoding", "字符编码")
                        .group("table-create", "目标表创建")
                        .description("执行 Doris Schema 变更时使用的字符编码。")
                        .build()
        );
    }

    @Override
    public List<String> getCustomOptionPrefixes() {
        return List.of("table.create.properties.", "sink.properties.",
                "table.create.auto-partition.properties.");
    }

    @Override
    public Map<String, String> executionOptions(ExecutionMode executionMode) {
        return java.util.Collections.singletonMap(
                "sink.enable.batch-mode", Boolean.toString(!executionMode.isStreaming()));
    }

    @Override
    public Map<String, String> connectionOptions(DataSourceParameters sink) {
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(sink.getType());
        if (processor == null) {
            throw new IllegalStateException("Doris datasource plugin is not installed");
        }

        ConnectionParam decoded = processor.createConnectionParams(sink.getConnectionParams());
        if (!(decoded instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException("Doris sink returned unsupported connection parameters");
        }

        BaseConnectionParam params = (BaseConnectionParam) decoded;
        String username = params.getUser();
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("Doris sink requires a datasource username");
        }

        JsonNode rawParameters = JSONUtils.parseObject(sink.getConnectionParams(), JsonNode.class);
        int feHttpPort = resolveFeHttpPort(rawParameters);

        Map<String, String> options = new LinkedHashMap<>();
        options.put("fenodes", toFeNodes(params.getAddress(), feHttpPort));
        options.put("username", username);
        String password = PasswordUtils.decodePassword(params.getPassword());
        options.put("password", password == null ? "" : password);

        String jdbcUrl = processor.getJdbcUrl(decoded);
        if (jdbcUrl != null && !jdbcUrl.trim().isEmpty()) {
            options.put("jdbc-url", jdbcUrl);
        }
        return options;
    }

    private static int resolveFeHttpPort(JsonNode rawParameters) {
        JsonNode configured = rawParameters == null ? null : rawParameters.get("httpPort");
        if (configured == null || configured.isNull()) {
            return DEFAULT_FE_HTTP_PORT;
        }

        final int port;
        try {
            if (configured.isNumber()) {
                if (!configured.isIntegralNumber()) {
                    throw new NumberFormatException("fractional port");
                }
                port = configured.asInt();
            } else if (configured.isTextual()) {
                port = Integer.parseInt(configured.asText().trim());
            } else {
                throw new NumberFormatException("unsupported port value");
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Doris FE HTTP port must be an integer", exception);
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Doris FE HTTP port must be between 1 and 65535");
        }
        return port;
    }

    private static String toFeNodes(String address, int httpPort) {
        if (address == null || address.trim().isEmpty()) {
            throw new IllegalArgumentException("Doris datasource FE address is required");
        }

        String authority = address.trim();
        int schemeSeparator = authority.indexOf("://");
        if (schemeSeparator >= 0) {
            authority = authority.substring(schemeSeparator + 3);
        }
        int pathSeparator = authority.indexOf('/');
        if (pathSeparator >= 0) {
            authority = authority.substring(0, pathSeparator);
        }
        if (authority.trim().isEmpty()) {
            throw new IllegalArgumentException("Doris datasource FE address is invalid");
        }

        String[] endpoints = authority.split(",");
        StringBuilder result = new StringBuilder();
        for (String endpoint : endpoints) {
            String value = endpoint.trim();
            if (value.isEmpty()) {
                throw new IllegalArgumentException("Doris datasource FE address is invalid");
            }
            String host;
            if (value.startsWith("[")) {
                int closingBracket = value.indexOf(']');
                if (closingBracket < 0) {
                    throw new IllegalArgumentException("Doris datasource FE address is invalid");
                }
                host = value.substring(0, closingBracket + 1);
            } else {
                int portSeparator = value.lastIndexOf(':');
                host = portSeparator > 0 ? value.substring(0, portSeparator) : value;
            }
            if (host.trim().isEmpty()) {
                throw new IllegalArgumentException("Doris datasource FE address is invalid");
            }
            if (result.length() > 0) {
                result.append(',');
            }
            result.append(host).append(':').append(httpPort);
        }
        return result.toString();
    }
}
