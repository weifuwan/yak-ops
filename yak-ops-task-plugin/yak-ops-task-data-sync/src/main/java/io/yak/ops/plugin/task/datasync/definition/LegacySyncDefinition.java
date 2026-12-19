package io.yak.ops.plugin.task.datasync.definition;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Endpoint;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Execution;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Intent;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.SchemaPolicy;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Settings;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Strategy;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Table;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.TableRef;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineBuilder;
import io.yak.ops.plugin.task.datasync.planner.SyncPlanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;

/** Read-only upgrade. A lossy conversion never becomes an editable form. */
public final class LegacySyncDefinition {

    private LegacySyncDefinition() {
    }

    public static JsonNode upgrade(JsonNode original, Scope scope, ConnectorRegistry registry,
                                   DataSourceParameters from, DataSourceParameters to) {
        JsonNode definition = original.path("definition");
        JsonNode source = definition.path("source");
        JsonNode sink = definition.path("sink");
        JsonNode pipeline = definition.path("pipeline");
        Mode mode = registry.source(from.getType(), source.path("type").asText()).mode();
        Strategy strategy = switch (source.path("scan.startup.mode").asText("")) {
            case "initial" -> Strategy.FULL_INCREMENTAL;
            case "latest-offset" -> Strategy.INCREMENTAL;
            default -> Strategy.FULL;
        };
        List<String> excluded = new ArrayList<>();
        if (source.hasNonNull("tables.exclude")) {
            for (String path : source.path("tables.exclude").asText().split(",")) {
                excluded.add(simpleName(path));
            }
        }
        List<String> events = new ArrayList<>();
        sink.path("exclude.schema.changes").forEach(event -> events.add(event.asText()));
        List<Table> tables = List.of();
        if (mode == Mode.OFFLINE || scope != Scope.DATABASE) {
            tables = mappings(definition);
        }
        Intent intent = new Intent(2, mode, strategy,
                endpoint(source, "tables", "tables.exclude", "scan.startup.mode",
                        "scan.incremental.snapshot.chunk.key-column"),
                endpoint(sink, "exclude.schema.changes"), tables, excluded,
                new SchemaPolicy(pipeline.path("schema.change.behavior").asText(null), events),
                execution(pipeline));
        SyncDefinition request = new SyncDefinition(scope, intent, null);
        JsonNode result = new PipelineBuilder(registry).build(new SyncPlanner(registry).plan(request, from, to));
        if (definition.equals(result.path("definition"))) {
            return result;
        }
        return original;
    }

    private static Endpoint endpoint(JsonNode node, String... reserved) {
        Map<String, JsonNode> options = new LinkedHashMap<>();
        node.fields().forEachRemaining(field -> options.put(field.getKey(), field.getValue()));
        options.remove("type");
        options.remove("datasource-id");
        options.keySet().removeAll(List.of(reserved));
        return new Endpoint(node.path("type").asText(), node.path("datasource-id").asText(), options);
    }

    private static List<Table> mappings(JsonNode definition) {
        Map<String, JsonNode> rules = new HashMap<>();
        definition.path("transform").forEach(rule -> rules.put(rule.path("source-table").asText(), rule));
        Map<String, String> keys = new HashMap<>();
        String chunks = definition.path("source").path("scan.incremental.snapshot.chunk.key-column").asText("");
        for (String chunk : chunks.split(";")) {
            String[] pair = chunk.split(":", 2);
            if (pair.length == 2) {
                keys.put(pair[0], pair[1]);
            }
        }
        List<Table> tables = new ArrayList<>();
        for (JsonNode route : definition.path("route")) {
            String path = route.path("source-table").asText();
            String[] parts = path.split("\\.");
            String schema = null;
            if (parts.length == 3) {
                schema = parts[1];
            }
            JsonNode rule = rules.getOrDefault(path, MissingNode.getInstance());
            tables.add(new Table(new TableRef(parts[0], schema, simpleName(path)),
                    simpleName(route.path("sink-table").asText()), keys.get(path), null,
                    rule.path("projection").asText(null), rule.path("filter").asText(null),
                    rule.path("primary-keys").asText(null)));
        }
        return tables;
    }

    private static String simpleName(String path) {
        return path.substring(path.lastIndexOf('.') + 1);
    }

    private static Execution execution(JsonNode pipeline) {
        JsonNode conf = pipeline.path("flink-conf");
        Settings settings = new Settings(conf.path("execution.checkpointing.interval").asText(null),
                conf.path("execution.checkpointing.num-retained").asInt(3),
                conf.path("execution.checkpointing.dir").asText(null),
                conf.path("restart-strategy.fixed-delay.attempts").asInt(3),
                conf.path("restart-strategy.fixed-delay.delay").asText(null));
        return new Execution(pipeline.path("parallelism").asInt(1),
                pipeline.path("local-time-zone").asText(null), settings);
    }
}
