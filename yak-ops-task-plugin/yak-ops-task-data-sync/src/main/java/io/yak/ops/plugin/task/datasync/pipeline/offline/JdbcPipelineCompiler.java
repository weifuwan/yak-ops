package io.yak.ops.plugin.task.datasync.pipeline.offline;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineCompiler;
import io.yak.ops.plugin.task.datasync.pipeline.common.PipelineCompilationSupport;
import io.yak.ops.plugin.task.datasync.pipeline.common.PipelineProfile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Compiles bounded JDBC reads into a Flink CDC Pipeline definition. */
public final class JdbcPipelineCompiler implements PipelineCompiler, PipelineProfile {

    private final PipelineCompilationSupport support = new PipelineCompilationSupport();

    @Override
    public String preview(
            JsonNode definition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        return support.preview(definition, sourceResource, sinkResource, this);
    }

    @Override
    public String build(TaskExecutionContext context, DataSyncParameters parameters) {
        return support.build(context, parameters, this);
    }

    @Override
    public void configure(ObjectNode sink, ObjectNode pipeline) {
        // A bounded JDBC read emits its initial CreateTableEvent, not ongoing CDC DDL changes.
        sink.remove("exclude.schema.changes");
        pipeline.put("schema.change.behavior", "ignore");
    }
}
