package io.yak.ops.plugin.task.datasync.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

/** Compiler for bounded JDBC snapshot synchronization. */
final class OfflinePipelineCompiler extends AbstractPipelineCompiler {

    @Override
    public boolean supports(JsonNode definition) {
        return definition != null
                && "jdbc".equalsIgnoreCase(definition.path("source").path("type").asText());
    }

    @Override
    protected boolean isOffline() {
        return true;
    }
}
