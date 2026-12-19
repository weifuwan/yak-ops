package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Column;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Endpoint;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Intent;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Settings;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Table;
import io.yak.ops.plugin.task.datasync.planner.SyncPlan;

import org.apache.flink.cdc.common.pipeline.PipelineOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class PlanRenderer {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    ObjectNode render(SyncPlan plan) {
        Intent intent = plan.request().intent();
        ObjectNode definition = JSON.objectNode();
        ObjectNode source = definition.putObject("source");
        ObjectNode sink = definition.putObject("sink");
        endpoint(source, intent.source());
        endpoint(sink, intent.sink());
        if (intent.mode() == Mode.REALTIME) {
            source.put("scan.startup.mode", ExecutionMode.startupMode(intent.strategy()));
        }
        ArrayNode routes = definition.putArray("route");
        if (plan.dynamicTables()) {
            String pattern = plan.sourceNamespace() + ".\\.*";
            source.put("tables", pattern);
            routes.addObject().put("source-table", pattern)
                    .put("sink-table", plan.targetNamespace() + ".<>").put("replace-symbol", "<>");
            if (!plan.exclusions().isEmpty()) {
                source.put("tables.exclude", String.join(",", plan.exclusions()));
            }
        } else {
            fixedTables(plan, definition, source, routes);
        }
        ObjectNode pipeline = definition.putObject("pipeline");
        if (plan.schemaEvolution()) {
            pipeline.put(PipelineOptions.PIPELINE_SCHEMA_CHANGE_BEHAVIOR.key(),
                    Objects.requireNonNullElse(intent.schema().behavior(), SyncDefaults.SCHEMA_BEHAVIOR));
            List<String> excluded = Objects.requireNonNullElse(intent.schema().exclude(),
                    SyncDefaults.EXCLUDED_EVENTS);
            ArrayNode events = sink.putArray("exclude.schema.changes");
            excluded.forEach(events::add);
        }
        pipeline.put(PipelineOptions.PIPELINE_PARALLELISM.key(),
                    Objects.requireNonNullElse(intent.execution().parallelism(), SyncDefaults.PARALLELISM).intValue());
        putText(pipeline, PipelineOptions.PIPELINE_LOCAL_TIME_ZONE.key(), intent.execution().timeZone());
        ExecutionMode mode = ExecutionMode.forStrategy(intent.strategy());
        pipeline.put(PipelineOptions.PIPELINE_EXECUTION_RUNTIME_MODE.key(), mode.name());
        if (mode.isStreaming()) {
            streaming(pipeline.putObject("flink-conf"), intent.execution().settings());
        }
        return definition;
    }

    private static void endpoint(ObjectNode node, Endpoint endpoint) {
        node.put("type", endpoint.type());
        node.put("datasource-id", endpoint.datasourceId());
        endpoint.options().forEach(node::set);
    }

    private static void streaming(ObjectNode config, Settings settings) {
        config.put("execution.checkpointing.interval", SyncDefaults.CHECKPOINT_INTERVAL);
        config.put("execution.checkpointing.num-retained", SyncDefaults.RETAINED_CHECKPOINTS);
        config.put("execution.checkpointing.externalized-checkpoint-retention", "RETAIN_ON_CANCELLATION");
        config.put("execution.checkpointing.storage", "filesystem");
        config.put("restart-strategy.type", "fixed-delay");
        config.put("restart-strategy.fixed-delay.attempts", SyncDefaults.RESTART_ATTEMPTS);
        config.put("restart-strategy.fixed-delay.delay", SyncDefaults.RESTART_DELAY);
        if (settings != null) {
            putText(config, "execution.checkpointing.interval", settings.checkpointInterval());
            putText(config, "execution.checkpointing.dir", settings.checkpointDirectory());
            putText(config, "restart-strategy.fixed-delay.delay", settings.restartDelay());
            if (settings.retainedCheckpoints() != null) {
                config.put("execution.checkpointing.num-retained", settings.retainedCheckpoints());
            }
            if (settings.restartAttempts() != null) {
                config.put("restart-strategy.fixed-delay.attempts", settings.restartAttempts());
            }
        }
    }

    private static void fixedTables(SyncPlan plan, ObjectNode definition, ObjectNode source, ArrayNode routes) {
        List<String> paths = new ArrayList<>();
        List<String> chunks = new ArrayList<>();
        ArrayNode transforms = JSON.arrayNode();
        for (SyncPlan.Mapping mapping : plan.mappings()) {
            Table row = mapping.rule();
            paths.add(mapping.source());
            routes.addObject().put("source-table", mapping.source()).put("sink-table", mapping.target());
            if (row.chunkKey() != null && !row.chunkKey().isBlank()) {
                chunks.add(mapping.source() + ":" + row.chunkKey().trim());
            }
            ObjectNode transform = JSON.objectNode();
            putText(transform, "projection", row.projection());
            putText(transform, "filter", row.filter());
            putText(transform, "primary-keys", row.primaryKeys());
            if (row.columns() != null) {
                List<String> expressions = new ArrayList<>();
                for (Column column : row.columns()) {
                    String expression = quote(column.source());
                    if (!column.source().equals(column.target())) {
                        expression += " AS " + quote(column.target());
                    }
                    expressions.add(expression);
                }
                transform.put("projection", String.join(", ", expressions));
            }
            if (!transform.isEmpty()) {
                transform.put("source-table", mapping.source());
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

    private static void putText(ObjectNode node, String key, String value) {
        if (value != null && !value.isBlank()) {
            node.put(key, value);
        }
    }

    private static String quote(String name) {
        return "`" + name.replace("`", "``") + "`";
    }
}
