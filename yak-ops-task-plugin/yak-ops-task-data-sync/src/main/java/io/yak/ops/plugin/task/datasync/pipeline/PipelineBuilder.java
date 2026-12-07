package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;

import com.fasterxml.jackson.databind.JsonNode;

/** Compatibility facade for the mode-specific pipeline compilers. */
public final class PipelineBuilder {

    private final PipelineCompilerResolver compilerResolver = new PipelineCompilerResolver();

    public String preview(
            JsonNode rawDefinition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        return compilerResolver.resolve(rawDefinition).preview(rawDefinition, sourceResource, sinkResource);
    }

    public String build(TaskExecutionContext context, DataSyncParameters parameters) {
        return compilerResolver.resolve(parameters.getDefinition()).build(context, parameters);
    }
}
