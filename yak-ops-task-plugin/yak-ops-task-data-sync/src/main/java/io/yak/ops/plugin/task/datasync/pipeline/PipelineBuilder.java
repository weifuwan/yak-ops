package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.planner.SyncPlan;
import io.yak.ops.plugin.task.datasync.connector.ConnectorConfigurationBuilder;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkPipelineParser;
import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkRuntimeConfigConfigurer;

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

    public ObjectNode build(SyncPlan plan) {
        ObjectNode parameters = plan.request().toParameters();
        PipelineValidator.rejectCredentials(parameters);
        ObjectNode definition = new PlanRenderer().render(plan);
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");
        runtimeConfigConfigurer.configure(pipeline.deepCopy(), executionMode(pipeline));
        parameters.set("definition", definition);
        return parameters;
    }

    public String preview(
            JsonNode rawDefinition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        ObjectNode definition = assemble(rawDefinition, sourceResource, sinkResource, null);
        ObjectNode source = (ObjectNode) definition.path("source");
        source.remove("server-id");
        maskPassword(source);
        maskPassword((ObjectNode) definition.path("sink"));
        Map<String, Object> yaml = JSONUtils.parseObject(
                JSONUtils.toJsonString(definition), new TypeReference<Map<String, Object>>() {
                });
        return YamlParserUtils.toBlockYAMLString(yaml);
    }

    public String build(TaskExecutionContext context, DataSyncParameters parameters) {
        parameters.validate();
        JsonNode definition = parameters.getDefinition();
        DataSourceParameters source = resolve(context, PipelineValidator.datasourceId(definition.path("source")));
        DataSourceParameters sink = resolve(context, PipelineValidator.datasourceId(definition.path("sink")));
        return JSONUtils.toJsonString(assemble(definition, source, sink, context));
    }

    public void validateTarget(JsonNode definition, DataSourceParameters source, DataSourceParameters sink) {
        validateSinkRouteForTarget(definition, sink);
        connectorConfigurationBuilder.validate(definition, source, sink);
    }

    private ObjectNode assemble(JsonNode rawDefinition, DataSourceParameters sourceResource,
                                DataSourceParameters sinkResource, TaskExecutionContext context) {
        if (rawDefinition == null || !rawDefinition.isObject()) {
            throw new IllegalArgumentException("definition: object required");
        }
        ObjectNode definition = (ObjectNode) rawDefinition.deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");

        validateTarget(definition, sourceResource, sinkResource);
        int parallelism = pipeline.path("parallelism").asInt(1);
        ExecutionMode executionMode = executionMode(pipeline);
        long taskId = 0L;
        long logicalTaskId = 0L;
        String database = null;
        if (context != null) {
            taskId = context.getTaskInstanceId();
            if (context.getWorkflowDefinitionCode() != null) {
                logicalTaskId = context.getWorkflowDefinitionCode();
            }
            connectorConfigurationBuilder.validateTaskIdentity(sourceResource, source, logicalTaskId);
            database = sourceDatabase(source);
            pipeline.put("name", context.getTaskName() + "-" + taskId);
        }
        Map<String, String> sourceOptions = connectorConfigurationBuilder.sourceOptions(
                sourceResource, source, taskId, parallelism, logicalTaskId, database);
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
        if (!pipeline.has("parallelism")) {
            pipeline.put("parallelism", 1);
        }
        runtimeConfigConfigurer.configure(pipeline, executionMode);
        return definition;
    }

    public PipelineDef parse(String pipelineDefinition) throws Exception {
        return parser.parse(pipelineDefinition);
    }

    private void validateSinkRouteForTarget(
            JsonNode definition, DataSourceParameters sinkResource) {
        if (connectorConfigurationBuilder.supportsSchemaPath(sinkResource, definition.path("sink"))) {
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

    private static String sourceDatabase(ObjectNode source) {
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
