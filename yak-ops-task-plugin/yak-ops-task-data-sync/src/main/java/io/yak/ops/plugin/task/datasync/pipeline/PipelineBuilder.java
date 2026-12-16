package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorConfigurationBuilder;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkPipelineParser;
import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkRuntimeConfigConfigurer;
import io.yak.ops.plugin.task.datasync.pipeline.common.SourceType;

import org.apache.flink.cdc.cli.utils.YamlParserUtils;
import org.apache.flink.cdc.composer.definition.PipelineDef;

import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Builds, previews, and parses native Flink CDC Pipeline definitions. */
public final class PipelineBuilder {

    private final ConnectorConfigurationBuilder connectorConfigurationBuilder;
    private final FlinkPipelineParser parser = new FlinkPipelineParser();
    private final FlinkRuntimeConfigConfigurer runtimeConfigConfigurer =
            new FlinkRuntimeConfigConfigurer();

    public PipelineBuilder() {
        this(new ConnectorConfigurationBuilder());
    }

    public PipelineBuilder(ConnectorRegistry registry) {
        this(new ConnectorConfigurationBuilder(registry));
    }

    private PipelineBuilder(ConnectorConfigurationBuilder connectorConfigurationBuilder) {
        this.connectorConfigurationBuilder = connectorConfigurationBuilder;
    }

    public String preview(
            JsonNode rawDefinition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        if (rawDefinition == null || !rawDefinition.isObject()) {
            throw new IllegalArgumentException("definition: object required");
        }
        ObjectNode definition = (ObjectNode) rawDefinition.deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");
        SourceType.fromConnectorType(source.path("type").asText());

        validateSinkRouteForTarget(definition, sinkResource);
        connectorConfigurationBuilder.validate(definition, sourceResource, sinkResource);
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        ExecutionMode executionMode = executionMode(pipeline);
        Map<String, String> sourceOptions = connectorConfigurationBuilder.sourceOptions(
                sourceResource, source, 0L, parallelism, 0L, null);
        Map<String, String> sinkOptions =
                connectorConfigurationBuilder.sinkOptions(sinkResource, sink, executionMode);

        parser.normalize(definition);
        sourceOptions.remove("server-id");
        source.remove("datasource-id");
        sink.remove("datasource-id");
        sourceOptions.forEach(source::put);
        sinkOptions.forEach(sink::put);
        maskPassword(source);
        maskPassword(sink);

        runtimeConfigConfigurer.configure(pipeline, executionMode);
        Map<String, Object> yaml = JSONUtils.parseObject(
                JSONUtils.toJsonString(definition), new TypeReference<Map<String, Object>>() {
                });
        return YamlParserUtils.toBlockYAMLString(yaml);
    }

    public String build(TaskExecutionContext context, DataSyncParameters parameters) {
        parameters.validate();
        ObjectNode definition = (ObjectNode) parameters.getDefinition().deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");

        SourceType sourceType = SourceType.fromConnectorType(source.path("type").asText());
        DataSourceParameters sourceResource = resolve(context, PipelineValidator.datasourceId(source));
        DataSourceParameters sinkResource = resolve(context, PipelineValidator.datasourceId(sink));
        validateSinkRouteForTarget(definition, sinkResource);
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        ExecutionMode executionMode = executionMode(pipeline);
        connectorConfigurationBuilder.validate(definition, sourceResource, sinkResource);

        long logicalTaskId = context.getWorkflowDefinitionCode() == null
                ? 0L
                : context.getWorkflowDefinitionCode();
        validateBuildContext(context, sourceType);
        Map<String, String> sourceOptions = connectorConfigurationBuilder.sourceOptions(
                sourceResource, source, context.getTaskInstanceId(), parallelism,
                logicalTaskId, sourceDatabase(source, sourceType));
        Map<String, String> sinkOptions =
                connectorConfigurationBuilder.sinkOptions(sinkResource, sink, executionMode);

        parser.normalize(definition);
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
        runtimeConfigConfigurer.configure(pipeline, executionMode);
        return JSONUtils.toJsonString(definition);
    }

    public PipelineDef parse(String pipelineDefinition) throws Exception {
        return parser.parse(pipelineDefinition);
    }

    private static void validateSinkRouteForTarget(
            JsonNode definition, DataSourceParameters sinkResource) {
        if (sinkResource.getType() == DbType.POSTGRESQL) {
            return;
        }
        JsonNode routes = definition.path("route");
        if (!routes.isArray()) {
            return;
        }
        for (JsonNode route : routes) {
            String sinkTable = route.path("sink-table").asText("");
            if (sinkTable.split("\\.", -1).length == 3) {
                throw new IllegalArgumentException(
                        "Three-part sink table routes (database.schema.table) require a PostgreSQL JDBC target");
            }
        }
    }

    private static void validateBuildContext(TaskExecutionContext context, SourceType sourceType) {
        if (sourceType != SourceType.POSTGRES_CDC) {
            return;
        }
        Long workflowCode = context.getWorkflowDefinitionCode();
        if (workflowCode == null || workflowCode <= 0) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC requires a stable workflow definition code for its replication slot");
        }
    }

    private static String sourceDatabase(ObjectNode source, SourceType sourceType) {
        if (sourceType != SourceType.POSTGRES_CDC) {
            return null;
        }
        String tables = source.path("tables").asText();
        int separator = tables.indexOf('.');
        return separator > 0 ? tables.substring(0, separator) : null;
    }

    private static ExecutionMode executionMode(ObjectNode pipeline) {
        return ExecutionMode.fromRuntimeMode(pipeline.path("execution.runtime-mode").asText());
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
