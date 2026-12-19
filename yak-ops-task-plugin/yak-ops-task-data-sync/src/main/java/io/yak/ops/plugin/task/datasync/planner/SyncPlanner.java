package io.yak.ops.plugin.task.datasync.planner;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineValidator;
import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkRuntimeConfigConfigurer;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Compiles an editable v2 request into a credential-free task snapshot. */
public final class SyncPlanner {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Map<String, String> ENGINE_KEYS = Map.of(
            "checkpointInterval", "execution.checkpointing.interval",
            "retainedCheckpoints", "execution.checkpointing.num-retained",
            "checkpointDirectory", "execution.checkpointing.dir",
            "restartAttempts", "restart-strategy.fixed-delay.attempts",
            "restartDelay", "restart-strategy.fixed-delay.delay");
    private final ConnectorRegistry registry;

    public SyncPlanner(ConnectorRegistry registry) {
        this.registry = registry;
    }

    public ObjectNode plan(JsonNode parameters, DataSourceParameters from, DataSourceParameters to) {
        JsonNode form = parameters.path("intent");
        PipelineValidator.rejectCredentials(form);
        require(form.path("version").isIntegralNumber() && form.path("version").asInt() == 2, "intent.version");
        require(form.path("schema").isObject(), "schema");
        String scope = required(parameters, "scope");
        JsonNode input = form.path("source");
        JsonNode output = form.path("sink");
        SourceProvider reader = registry.source(from.getType(), required(input, "type"));
        SinkProvider writer = registry.sink(to.getType(), required(output, "type"));
        boolean batch = reader.getSourceType().isJdbc();
        String mode = required(form, "mode");
        require(batch && "OFFLINE".equals(mode) || !batch && "REALTIME".equals(mode), "mode");

        ObjectNode result = JSON.objectNode();
        result.put("scope", scope);
        result.set("intent", form.deepCopy());
        ObjectNode definition = result.putObject("definition");
        ObjectNode source = definition.putObject("source");
        ObjectNode sink = definition.putObject("sink");
        reader.getInitialOptions().forEach((key, value) -> source.put(key, String.valueOf(value)));
        endpoint(source, input, reader.getOptions(), reader.getCustomOptionPrefixes());
        endpoint(sink, output, writer.getOptions(), writer.getCustomOptionPrefixes());
        ObjectNode pipeline = definition.putObject("pipeline");
        configure(form, reader, source, sink, pipeline);
        String sourceNamespace = reader.namespace(from);
        String sinkNamespace = writer.namespace(to);
        ArrayNode routes = definition.putArray("route");
        JsonNode tables = form.path("tables");
        JsonNode excluded = form.path("excludeTables");
        require(tables.isArray() && excluded.isArray(), "tables / excludeTables");
        if ("DATABASE".equals(scope) && !batch) {
            require(tables.isEmpty(), "动态整库不接受固定映射");
            String pattern = sourceNamespace + ".\\.*";
            source.put("tables", pattern);
            routes.addObject().put("source-table", pattern)
                    .put("sink-table", sinkNamespace + ".<>").put("replace-symbol", "<>");
            List<String> paths = new ArrayList<>();
            for (JsonNode item : excluded) {
                paths.add(sourceNamespace + "." + identifier(item.asText("")));
            }
            if (!paths.isEmpty()) {
                source.put("tables.exclude", String.join(",", paths));
            }
        } else {
            require(excluded.isEmpty(), "仅实时整库支持排除表");
            fixedTables(tables, sourceNamespace, sinkNamespace, definition, source, routes);
            if (source.has("scan.incremental.snapshot.chunk.key-column")) {
                require(reader.getSourceType().supportsChunkKey(), "当前来源不支持切分列");
            }
        }
        new FlinkRuntimeConfigConfigurer().configure(pipeline.deepCopy(),
                ExecutionMode.fromRuntimeMode(pipeline.path("execution.runtime-mode").asText()));
        return result;
    }

    private static void endpoint(ObjectNode node, JsonNode input, List<ConnectorOption> options,
                                 List<String> prefixes) {
        node.put("type", required(input, "type"));
        node.put("datasource-id", required(input, "datasourceId"));
        JsonNode values = input.path("options");
        require(values.isObject(), "options");
        values.fields().forEachRemaining(field -> {
            String key = field.getKey();
            require(options.stream().anyMatch(option -> key.equals(option.getKey()))
                    || prefixes.stream().anyMatch(key::startsWith), "不支持的连接器参数 " + key);
            require(field.getValue().isValueNode() && !field.getValue().isNull(), key);
            node.set(key, field.getValue());
        });
    }

    private static void configure(JsonNode form, SourceProvider reader, ObjectNode source,
                                  ObjectNode sink, ObjectNode pipeline) {
        String strategy = required(form, "strategy");
        boolean streaming = !"FULL".equals(strategy);
        if (reader.getSourceType().isJdbc()) {
            require(!streaming, "离线同步只支持全量");
        } else {
            switch (strategy) {
                case "FULL_INCREMENTAL": source.put("scan.startup.mode", "initial"); break;
                case "INCREMENTAL": source.put("scan.startup.mode", "latest-offset"); break;
                case "FULL": source.put("scan.startup.mode", "snapshot"); break;
                default: throw new IllegalArgumentException("strategy");
            }
        }
        JsonNode execution = form.path("execution");
        require(execution.isObject(), "execution");
        require(!execution.has("settings") || execution.path("settings").isObject(), "execution.settings");
        if (execution.has("parallelism")) {
            pipeline.set("parallelism", execution.get("parallelism"));
        } else {
            pipeline.put("parallelism", 1);
        }
        if (execution.hasNonNull("timeZone")) {
            pipeline.put("local-time-zone", required(execution, "timeZone"));
        }
        if (reader.supportsSchemaEvolution()) {
            JsonNode schema = form.path("schema");
            pipeline.put("schema.change.behavior", schema.path("behavior").asText("evolve"));
            if (schema.has("exclude")) {
                sink.set("exclude.schema.changes", schema.get("exclude"));
            } else {
                sink.putArray("exclude.schema.changes").add("drop.column").add("truncate.table").add("drop.table");
            }
        }
        if (!streaming) {
            pipeline.put("execution.runtime-mode", "BATCH");
            return;
        }
        pipeline.put("execution.runtime-mode", "STREAMING");
        ObjectNode config = pipeline.putObject("flink-conf");
        config.put("execution.checkpointing.interval", "30s");
        config.put("execution.checkpointing.num-retained", 3);
        config.put("execution.checkpointing.externalized-checkpoint-retention", "RETAIN_ON_CANCELLATION");
        config.put("execution.checkpointing.storage", "filesystem");
        config.put("restart-strategy.type", "fixed-delay");
        config.put("restart-strategy.fixed-delay.attempts", 3);
        config.put("restart-strategy.fixed-delay.delay", "10s");
        execution.path("settings").fields().forEachRemaining(field -> {
            String key = ENGINE_KEYS.get(field.getKey());
            require(key != null && field.getValue().isValueNode() && !field.getValue().isNull(),
                    "不支持的执行参数 " + field.getKey());
            config.set(key, field.getValue());
        });
    }

    private static void fixedTables(JsonNode tables, String from, String to, ObjectNode definition,
                                    ObjectNode source, ArrayNode routes) {
        List<String> paths = new ArrayList<>();
        List<String> chunks = new ArrayList<>();
        ArrayNode transforms = JSON.arrayNode();
        String database = from.split("\\.")[0];
        for (JsonNode row : tables) {
            JsonNode table = row.path("source");
            String name = identifier(required(table, "table"));
            String path = from + "." + name;
            require(table.path("database").asText(database).equals(database),
                    "来源库已变更，请重新选择表");
            if (table.hasNonNull("schema") && !table.path("schema").asText().isBlank()) {
                require(from.endsWith("." + identifier(table.path("schema").asText())), "来源 Schema 不匹配");
            }
            paths.add(path);
            String target = row.path("target").asText("").trim();
            if (target.isEmpty()) {
                target = name;
            }
            routes.addObject().put("source-table", path).put("sink-table", to + "." + identifier(target));
            String chunk = row.path("chunkKey").asText("").trim();
            if (!chunk.isEmpty()) {
                require(!chunk.contains(";") && !chunk.contains(":"), "chunkKey");
                chunks.add(path + ":" + chunk);
            }
            ObjectNode transform = JSON.objectNode();
            for (String key : List.of("projection", "filter", "primary-keys")) {
                if (!row.path(key).asText("").isBlank()) {
                    transform.put(key, row.get(key).asText());
                }
            }
            if (row.has("columns")) {
                require(!transform.has("projection"), "字段映射和自定义投影不能同时设置");
                transform.put("projection", projection(row.get("columns")));
            }
            if (!transform.isEmpty()) {
                transform.put("source-table", path);
                transforms.add(transform);
            }
        }
        source.put("tables", String.join(",", paths));
        if (!chunks.isEmpty()) {
            source.put("scan.incremental.snapshot.chunk.key-column", String.join(";", chunks));
        }
        if (!transforms.isEmpty()) {
            definition.set("transform", transforms);
        }
    }

    private static String projection(JsonNode fields) {
        require(fields.isArray() && !fields.isEmpty(), "至少保留一个同步字段");
        Set<String> targets = new HashSet<>();
        List<String> expressions = new ArrayList<>();
        for (JsonNode field : fields) {
            String source = required(field, "source");
            String target = required(field, "target");
            require(targets.add(target.trim().toLowerCase(Locale.ROOT)), "重复目标字段 " + target);
            String expression = quote(source);
            if (!source.equals(target)) {
                expression += " AS " + quote(target);
            }
            expressions.add(expression);
        }
        return String.join(", ", expressions);
    }

    private static String quote(String name) {
        return "`" + name.replace("`", "``") + "`";
    }

    private static String identifier(String value) {
        require(value.matches("[A-Za-z0-9_$-]+"), "无效的库、Schema 或表名 " + value);
        return value;
    }

    private static String required(JsonNode node, String key) {
        require(node.path(key).isTextual() && !node.path(key).asText().isBlank(), key + " 不能为空");
        return node.path(key).asText();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
