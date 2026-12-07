package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;

import org.apache.flink.cdc.cli.parser.YamlPipelineDefinitionParser;
import org.apache.flink.cdc.cli.utils.YamlParserUtils;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.cdc.composer.definition.PipelineDef;

import java.io.File;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Compiles a connector-independent Pipeline definition into executable Flink CDC YAML. */
abstract class AbstractPipelineCompiler implements PipelineCompiler {

    protected abstract boolean isOffline();

    private static final Pattern RESTART_DELAY_PATTERN =
            Pattern.compile("^(\\d+)(ms|s|min|m|h|d)$", Pattern.CASE_INSENSITIVE);

    private final ConnectorRegistry connectors = new ConnectorRegistry();

    @Override
    public final String preview(
                          JsonNode rawDefinition,
                          DataSourceParameters sourceResource,
                          DataSourceParameters sinkResource) {
        ObjectNode definition = (ObjectNode) rawDefinition.deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");
        connectors.validateConnectors(definition, sourceResource, sinkResource);
        connectors.validateConnectorOptions(definition, sourceResource, sinkResource);
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        ExecutionMode executionMode = executionMode(pipeline);

        Map<String, String> sourceOptions = connectors
                .source(sourceResource.getType(), source.path("type").asText())
                .connectionOptions(sourceResource, 0L, parallelism);
        SinkProvider sinkProvider = connectors.sink(sinkResource.getType(), sink.path("type").asText());
        Map<String, String> sinkOptions = new LinkedHashMap<>(sinkProvider.connectionOptions(sinkResource));
        applySinkOptionDefaults(sink, sinkProvider.getOptions(), sinkOptions);
        configureSinkMode(sink, sinkOptions, executionMode);
        configureMode(sink, pipeline);

        sourceOptions.remove("server-id");
        source.remove("datasource-id");
        sink.remove("datasource-id");
        sourceOptions.forEach(source::put);
        sinkOptions.forEach(sink::put);
        maskPassword(source);
        maskPassword(sink);

        if (executionMode.isStreaming()) {
            configureCheckpointing(pipeline);
        } else {
            clearCheckpointing(pipeline);
        }

        Map<String, Object> yaml = JSONUtils.parseObject(
                JSONUtils.toJsonString(definition), new TypeReference<Map<String, Object>>() {
                });
        return YamlParserUtils.toBlockYAMLString(yaml);
    }

    @Override
    public final String build(TaskExecutionContext context, DataSyncParameters parameters) {
        parameters.validate();
        ObjectNode definition = (ObjectNode) parameters.getDefinition().deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");

        DataSourceParameters sourceResource = resolve(context, PipelineValidator.datasourceId(source));
        DataSourceParameters sinkResource = resolve(context, PipelineValidator.datasourceId(sink));
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        ExecutionMode executionMode = executionMode(pipeline);
        connectors.validateConnectors(definition, sourceResource, sinkResource);
        connectors.validateConnectorOptions(definition, sourceResource, sinkResource);
        long logicalTaskId = context.getWorkflowDefinitionCode() == null
                ? 0L
                : context.getWorkflowDefinitionCode();
        if ("postgres".equalsIgnoreCase(source.path("type").asText()) && logicalTaskId <= 0) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC requires a stable workflow definition code for its replication slot");
        }
        String sourceDatabase = null;
        if ("postgres".equalsIgnoreCase(source.path("type").asText())) {
            String sourceTables = source.path("tables").asText();
            int separator = sourceTables.indexOf('.');
            if (separator > 0) {
                sourceDatabase = sourceTables.substring(0, separator);
            }
        }
        Map<String, String> sourceOptions = connectors
                .source(sourceResource.getType(), source.path("type").asText())
                .connectionOptions(
                        sourceResource, context.getTaskInstanceId(), parallelism,
                        logicalTaskId, sourceDatabase);
        SinkProvider sinkProvider = connectors.sink(sinkResource.getType(), sink.path("type").asText());
        Map<String, String> sinkOptions = new LinkedHashMap<>(sinkProvider.connectionOptions(sinkResource));
        applySinkOptionDefaults(sink, sinkProvider.getOptions(), sinkOptions);
        configureSinkMode(sink, sinkOptions, executionMode);
        configureMode(sink, pipeline);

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
        if (executionMode.isStreaming()) {
            configureCheckpointing(pipeline);
        } else {
            clearCheckpointing(pipeline);
        }
        return JSONUtils.toJsonString(definition);
    }

    @Override
    public final PipelineDef parse(String pipelineDefinition) throws Exception {
        return new YamlPipelineDefinitionParser().parse(pipelineDefinition, new Configuration());
    }

    private void configureMode(ObjectNode sink, ObjectNode pipeline) {
        if (!isOffline()) {
            return;
        }
        // A bounded JDBC read emits the initial CreateTableEvent, not ongoing CDC DDL changes.
        sink.remove("exclude.schema.changes");
        pipeline.put("schema.change.behavior", "ignore");
    }

    private static ExecutionMode executionMode(ObjectNode pipeline) {
        return ExecutionMode.fromRuntimeMode(pipeline.path("execution.runtime-mode").asText());
    }

    /**
     * Keeps user-configured schema options authoritative and materializes schema defaults
     * when the connector itself does not provide a value.
     */
    private static void applySinkOptionDefaults(
            ObjectNode sink, List<ConnectorOption> options, Map<String, String> sinkOptions) {
        for (ConnectorOption option : options) {
            String key = option.getKey();
            JsonNode configured = sink.get(key);
            if (configured != null && !configured.isNull()) {
                sinkOptions.remove(key);
                continue;
            }
            Object defaultValue = option.getDefaultValue();
            if (defaultValue != null && !sinkOptions.containsKey(key)) {
                sinkOptions.put(key, String.valueOf(defaultValue));
            }
        }
    }

    private static void configureSinkMode(
            ObjectNode sink, Map<String, String> sinkOptions, ExecutionMode executionMode) {
        if (!"doris".equalsIgnoreCase(sink.path("type").asText())) {
            return;
        }
        sinkOptions.put("sink.enable.batch-mode", Boolean.toString(!executionMode.isStreaming()));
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
            if (key.startsWith("execution.checkpointing.")
                    || key.startsWith("restart-strategy.")
                    || "state.checkpoints.dir".equals(key)) {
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
        configureRestartStrategy(flinkConf);
    }

    private static void configureRestartStrategy(ObjectNode flinkConf) {
        // DataSync streaming jobs must never inherit Flink's unbounded default restart strategy.
        flinkConf.put("restart-strategy.type", "fixed-delay");

        String attemptsKey = "restart-strategy.fixed-delay.attempts";
        JsonNode configuredAttempts = flinkConf.get(attemptsKey);
        int attempts = 3;
        if (configuredAttempts != null && !configuredAttempts.isNull()) {
            try {
                if (configuredAttempts.isIntegralNumber() && configuredAttempts.canConvertToInt()) {
                    attempts = configuredAttempts.intValue();
                } else if (configuredAttempts.isTextual()) {
                    attempts = Integer.parseInt(configuredAttempts.asText().trim());
                } else {
                    throw new NumberFormatException("unsupported value");
                }
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(
                        attemptsKey + " must be an integer between 0 and 100", exception);
            }
        }
        if (attempts < 0 || attempts > 100) {
            throw new IllegalArgumentException(attemptsKey + " must be an integer between 0 and 100");
        }
        flinkConf.put(attemptsKey, attempts);

        String delayKey = "restart-strategy.fixed-delay.delay";
        JsonNode configuredDelay = flinkConf.get(delayKey);
        String delay = configuredDelay == null || configuredDelay.isNull()
                ? "10s"
                : configuredDelay.asText().trim();
        if (!isPositiveDuration(delay)) {
            throw new IllegalArgumentException(delayKey + " must be a positive duration, for example 10s");
        }
        flinkConf.put(delayKey, delay);
    }

    private static boolean isPositiveDuration(String value) {
        String normalized = value.replaceAll("\\s+", "");
        Matcher matcher = RESTART_DELAY_PATTERN.matcher(normalized);
        if (matcher.matches()) {
            try {
                return Long.parseLong(matcher.group(1)) > 0;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        try {
            return Duration.parse(normalized).compareTo(Duration.ZERO) > 0;
        } catch (DateTimeParseException ignored) {
            return false;
        }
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
