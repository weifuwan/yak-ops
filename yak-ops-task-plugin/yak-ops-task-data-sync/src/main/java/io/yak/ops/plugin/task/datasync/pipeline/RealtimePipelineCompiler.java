package io.yak.ops.plugin.task.datasync.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

/** Compiler for MySQL and PostgreSQL CDC synchronization. */
final class RealtimePipelineCompiler extends AbstractPipelineCompiler {

    @Override
    public boolean supports(JsonNode definition) {
        if (definition == null) {
            return false;
        }
        String sourceType = definition.path("source").path("type").asText();
        return "mysql".equalsIgnoreCase(sourceType) || "postgres".equalsIgnoreCase(sourceType);
    }

    @Override
    protected boolean isOffline() {
        return false;
    }
}
