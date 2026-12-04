package io.yak.ops.plugin.task.datasync;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;

import org.apache.flink.cdc.cli.utils.YamlParserUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Compiles a connector-independent Pipeline definition into executable Flink CDC YAML. */
public final class DataSyncPipelineBuilder {

    private final DataSyncConnectorRegistry providers = new DataSyncConnectorRegistry();

    public List<String> supportedSourceTypes(String connectorType) {
        return providers.supportedSourceTypes(connectorType);
    }

    public List<String> supportedSinkTypes(String connectorType) {
        return providers.supportedSinkTypes(connectorType);
    }

    public List<String> supportedSinkTypes() {
        return providers.supportedSinkTypes();
    }

    /** Validates that selected datasource types have installed providers for this Pipeline. */
    public void validateConnectors(
            JsonNode rawDefinition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        JsonNode source = rawDefinition.path("source");
        JsonNode sink = rawDefinition.path("sink");
        providers.source(sourceResource.getType(), source.path("type").asText());
        providers.sink(sinkResource.getType(), sink.path("type").asText());
    }

    public String preview(
                          JsonNode rawDefinition,
                          DataSourceParameters sourceResource,
                          DataSourceParameters sinkResource) {
        ObjectNode definition = (ObjectNode) rawDefinition.deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;

        Map<String, String> sourceOptions = providers
                .source(sourceResource.getType(), source.path("type").asText())
                .connectionOptions(sourceResource, 0L, parallelism);
        Map<String, String> sinkOptions = new LinkedHashMap<>(providers
                .sink(sinkResource.getType(), sink.path("type").asText())
                .connectionOptions(sinkResource));
        configureSinkMode(sink, sinkOptions, pipeline);

        sourceOptions.remove("server-id");
        source.remove("datasource-id");
        sink.remove("datasource-id");
        sourceOptions.forEach(source::put);
        sinkOptions.forEach(sink::put);
        maskPassword(source);
        maskPassword(sink);

        String runtimeMode = pipeline.path("execution.runtime-mode").asText("STREAMING");
        if ("STREAMING".equalsIgnoreCase(runtimeMode)) {
            configureCheckpointing(pipeline);
        } else if ("BATCH".equalsIgnoreCase(runtimeMode)) {
            clearCheckpointing(pipeline);
        } else {
            throw new IllegalArgumentException("Unsupported DATA_SYNC execution.runtime-mode: " + runtimeMode);
        }

        Map<String, Object> yaml = JSONUtils.parseObject(
                JSONUtils.toJsonString(definition), new TypeReference<Map<String, Object>>() {
                });
        return YamlParserUtils.toBlockYAMLString(yaml);
    }

    String build(TaskExecutionContext context, DataSyncParameters parameters) {
        parameters.validate();
        ObjectNode definition = (ObjectNode) parameters.getDefinition().deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");

        DataSourceParameters sourceResource = resolve(context, DataSyncParameters.datasourceId(source));
        DataSourceParameters sinkResource = resolve(context, DataSyncParameters.datasourceId(sink));
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        Map<String, String> sourceOptions = providers
                .source(sourceResource.getType(), source.path("type").asText())
                .connectionOptions(sourceResource, context.getTaskInstanceId(), parallelism);
        Map<String, String> sinkOptions = new LinkedHashMap<>(providers
                .sink(sinkResource.getType(), sink.path("type").asText())
                .connectionOptions(sinkResource));
        configureSinkMode(sink, sinkOptions, pipeline);

        source.remove("datasource-id");
        sink.remove("datasource-id");
        sourceOptions.forEach(source::put);
        sinkOptions.forEach(sink::put);

        if (pipeline.has("local-time-zone") && !source.has("server-time-zone")) {
            source.put("server-time-zone", pipeline.path("local-time-zone").asText());
        }
        pipeline.put("name", context.getTaskName() + "-" + context.getTaskInstanceId());
        if (!pipeline.has("parallelism")) {
            pipeline.put("parallelism", 1);
        }
        String runtimeMode = pipeline.path("execution.runtime-mode").asText("STREAMING");
        if ("STREAMING".equalsIgnoreCase(runtimeMode)) {
            configureCheckpointing(pipeline);
        } else if ("BATCH".equalsIgnoreCase(runtimeMode)) {
            clearCheckpointing(pipeline);
        } else {
            throw new IllegalArgumentException("Unsupported DATA_SYNC execution.runtime-mode: " + runtimeMode);
        }
        return JSONUtils.toJsonString(definition);
    }

    private static void configureSinkMode(
            ObjectNode sink, Map<String, String> sinkOptions, ObjectNode pipeline) {
        if (!"doris".equalsIgnoreCase(sink.path("type").asText())) {
            return;
        }
        boolean batchMode = "BATCH".equalsIgnoreCase(
                pipeline.path("execution.runtime-mode").asText("STREAMING"));
        sinkOptions.put("sink.enable.batch-mode", Boolean.toString(batchMode));
    }

    private static void clearCheckpointing(ObjectNode pipeline) {
        JsonNode configured = pipeline.get("flink-conf");
        if (configured == null || configured.isNull()) {
            return;
        }
        if (!configured.isObject()) {
            throw new IllegalArgumentException("pipeline.flink-conf must be an object");
        }
        ObjectNode flinkConf = (ObjectNode) configured;
        List<String> checkpointKeys = new ArrayList<>();
        flinkConf.fieldNames().forEachRemaining(key -> {
            if (key.startsWith("execution.checkpointing.") || "state.checkpoints.dir".equals(key)) {
                checkpointKeys.add(key);
            }
        });
        flinkConf.remove(checkpointKeys);
        if (flinkConf.isEmpty()) {
            pipeline.remove("flink-conf");
        }
    }

    private static void configureCheckpointing(ObjectNode pipeline) {
        JsonNode configured = pipeline.get("flink-conf");
        ObjectNode flinkConf;
        if (configured == null || configured.isNull()) {
            flinkConf = pipeline.putObject("flink-conf");
        } else if (configured.isObject()) {
            flinkConf = (ObjectNode) configured;
        } else {
            throw new IllegalArgumentException("pipeline.flink-conf must be an object");
        }

        if (!flinkConf.has("execution.checkpointing.interval")) {
            throw new IllegalArgumentException(
                    "pipeline.flink-conf.execution.checkpointing.interval must be configured in the engine settings");
        }
        String interval = flinkConf.path("execution.checkpointing.interval").asText().replaceAll("\\s+", "");
        if (interval.isEmpty() || interval.matches("(?i)^0+(\\.0+)?(ms|s|m|min|h|d)?$")
                || "PT0S".equalsIgnoreCase(interval)) {
            throw new IllegalArgumentException(
                    "pipeline.flink-conf.execution.checkpointing.interval must be a positive duration");
        }
        if (!flinkConf.has("execution.checkpointing.num-retained")) {
            throw new IllegalArgumentException(
                    "pipeline.flink-conf.execution.checkpointing.num-retained must be configured in the engine settings");
        }
        JsonNode retained = flinkConf.get("execution.checkpointing.num-retained");
        int retainedCount;
        try {
            retainedCount = retained.isNumber()
                    ? retained.asInt()
                    : Integer.parseInt(retained.asText());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "pipeline.flink-conf.execution.checkpointing.num-retained must be an integer >= 3",
                    exception);
        }
        if (retainedCount < 3) {
            // Keep enough recovery points for the Master's retention window.
            flinkConf.put("execution.checkpointing.num-retained", 3);
        }
        String retention = flinkConf.path("execution.checkpointing.externalized-checkpoint-retention").asText();
        if (!"RETAIN_ON_CANCELLATION".equalsIgnoreCase(retention)) {
            throw new IllegalArgumentException(
                    "pipeline.flink-conf.execution.checkpointing.externalized-checkpoint-retention "
                            + "must be RETAIN_ON_CANCELLATION for recoverable DataSync tasks");
        }
        String storage = flinkConf.path("execution.checkpointing.storage").asText();
        if (!"filesystem".equalsIgnoreCase(storage)) {
            throw new IllegalArgumentException(
                    "pipeline.flink-conf.execution.checkpointing.storage must be filesystem");
        }
        if (!flinkConf.has("execution.checkpointing.dir")) {
            JsonNode legacyDirectory = flinkConf.get("state.checkpoints.dir");
            if (legacyDirectory != null && !legacyDirectory.isNull()
                    && !legacyDirectory.asText().trim().isEmpty()) {
                flinkConf.set("execution.checkpointing.dir", legacyDirectory.deepCopy());
            } else {
                flinkConf.put("execution.checkpointing.dir", checkpointDirectory());
            }
        }
        flinkConf.remove("state.checkpoints.dir");
    }

    private static String checkpointDirectory() {
        String configured = System.getProperty("yak.ops.data-sync.checkpoint-directory");
        if (configured == null || configured.trim().isEmpty()) {
            configured = System.getenv("YAK_OPS_DATA_SYNC_CHECKPOINT_DIRECTORY");
        }
        if (configured != null && !configured.trim().isEmpty()) {
            return configured.trim();
        }
        return new File(new File(System.getProperty("user.dir"), "data"),
                "yak-ops/data-sync/checkpoints").toURI().toString();
    }

    private static void maskPassword(ObjectNode endpoint) {
        if (endpoint.has("password")) {
            endpoint.put("password", "******");
        }
    }

    private static DataSourceParameters resolve(TaskExecutionContext context, int id) {
        DataSourceParameters datasource = (DataSourceParameters) context.getResourceParametersHelper()
                .getResourceParameters(ResourceType.DATASOURCE, id);
        if (datasource == null) {
            throw new IllegalArgumentException("Datasource not available in task context: " + id);
        }
        return datasource;
    }
}
