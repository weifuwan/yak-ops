package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.pipeline.common.FlinkPipelineParser;
import org.apache.flink.cdc.composer.definition.PipelineDef;

import com.fasterxml.jackson.databind.JsonNode;

/** Unified entry point for pipeline preview, build, and Flink parsing. */
public final class PipelineBuilder {

    private final PipelineCompilerFactory compilerFactory = new PipelineCompilerFactory();
    private final FlinkPipelineParser parser = new FlinkPipelineParser();

    public String preview(
            JsonNode rawDefinition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        return compilerFactory.resolve(rawDefinition).preview(rawDefinition, sourceResource, sinkResource);
    }

    public String build(TaskExecutionContext context, DataSyncParameters parameters) {
        return compilerFactory.resolve(parameters.getDefinition()).build(context, parameters);
    }

    public PipelineDef parse(String pipelineDefinition) throws Exception {
        return parser.parse(pipelineDefinition);
    }
}
