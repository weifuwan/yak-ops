package io.yak.ops.plugin.task.datasync.pipeline.common;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.connector.ConnectorConfigurationBuilder;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineValidator;

import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;


import org.apache.flink.cdc.cli.utils.YamlParserUtils;



import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Assembles a Pipeline definition using connector and runtime configuration components. */
public final class PipelineCompilationSupport {

    private final ConnectorConfigurationBuilder connectorConfigurationBuilder = new ConnectorConfigurationBuilder();
    private final FlinkRuntimeConfigConfigurer runtimeConfigConfigurer = new FlinkRuntimeConfigConfigurer();

    public String preview(
            JsonNode rawDefinition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource,
            PipelineProfile profile) {
        ObjectNode definition = (ObjectNode) rawDefinition.deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");
        connectorConfigurationBuilder.validate(definition, sourceResource, sinkResource);
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        ExecutionMode executionMode = executionMode(pipeline);

        Map<String, String> sourceOptions = connectorConfigurationBuilder.sourceOptions(
                sourceResource, source, 0L, parallelism, 0L, null);
        Map<String, String> sinkOptions =
                connectorConfigurationBuilder.sinkOptions(sinkResource, sink, executionMode);
        profile.configure(sink, pipeline);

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

    public String build(
            TaskExecutionContext context, DataSyncParameters parameters, PipelineProfile profile) {
        parameters.validate();
        ObjectNode definition = (ObjectNode) parameters.getDefinition().deepCopy();
        ObjectNode source = (ObjectNode) definition.path("source");
        ObjectNode sink = (ObjectNode) definition.path("sink");
        ObjectNode pipeline = (ObjectNode) definition.path("pipeline");

        DataSourceParameters sourceResource = resolve(context, PipelineValidator.datasourceId(source));
        DataSourceParameters sinkResource = resolve(context, PipelineValidator.datasourceId(sink));
        int parallelism = pipeline.has("parallelism") ? pipeline.get("parallelism").asInt() : 1;
        ExecutionMode executionMode = executionMode(pipeline);
        connectorConfigurationBuilder.validate(definition, sourceResource, sinkResource);
        long logicalTaskId = context.getWorkflowDefinitionCode() == null
                ? 0L
                : context.getWorkflowDefinitionCode();
        profile.validateBuildContext(context, source);
        Map<String, String> sourceOptions = connectorConfigurationBuilder.sourceOptions(
                sourceResource, source, context.getTaskInstanceId(), parallelism,
                logicalTaskId, profile.sourceDatabase(source));
        Map<String, String> sinkOptions =
                connectorConfigurationBuilder.sinkOptions(sinkResource, sink, executionMode);
        profile.configure(sink, pipeline);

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
