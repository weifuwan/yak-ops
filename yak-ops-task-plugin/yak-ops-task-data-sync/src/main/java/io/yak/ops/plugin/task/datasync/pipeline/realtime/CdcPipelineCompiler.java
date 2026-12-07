package io.yak.ops.plugin.task.datasync.pipeline.realtime;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.DataSyncParameters;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineCompiler;
import io.yak.ops.plugin.task.datasync.pipeline.common.PipelineCompilationSupport;
import io.yak.ops.plugin.task.datasync.pipeline.common.PipelineProfile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Compiles MySQL and PostgreSQL CDC pipelines. */
public final class CdcPipelineCompiler implements PipelineCompiler, PipelineProfile {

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
    public void validateBuildContext(TaskExecutionContext context, ObjectNode source) {
        if (!"postgres".equalsIgnoreCase(source.path("type").asText())) {
            return;
        }
        Long workflowCode = context.getWorkflowDefinitionCode();
        if (workflowCode == null || workflowCode <= 0) {
            throw new IllegalArgumentException(
                    "PostgreSQL CDC requires a stable workflow definition code for its replication slot");
        }
    }

    @Override
    public String sourceDatabase(ObjectNode source) {
        if (!"postgres".equalsIgnoreCase(source.path("type").asText())) {
            return null;
        }
        String tables = source.path("tables").asText();
        int separator = tables.indexOf('.');
        return separator > 0 ? tables.substring(0, separator) : null;
    }
}
