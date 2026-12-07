package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;

import com.fasterxml.jackson.databind.JsonNode;

/** Compiles one Data Sync execution profile into a Flink CDC pipeline definition. */
public interface PipelineCompiler {

    String preview(
            JsonNode definition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource);

    String build(TaskExecutionContext context, DataSyncParameters parameters);
}
