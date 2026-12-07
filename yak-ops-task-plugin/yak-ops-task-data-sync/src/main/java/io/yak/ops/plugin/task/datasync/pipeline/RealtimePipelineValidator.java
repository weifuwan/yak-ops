package io.yak.ops.plugin.task.datasync.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

/** Validates CDC pipelines and their schema-evolution settings. */
public final class RealtimePipelineValidator extends AbstractPipelineValidator {

    public void validate(JsonNode definition, String scope) {
        String sourceType = definition == null ? "" : definition.path("source").path("type").asText();
        if (!"mysql".equalsIgnoreCase(sourceType) && !"postgres".equalsIgnoreCase(sourceType)) {
            throw new IllegalArgumentException("Realtime synchronization requires a MySQL or PostgreSQL CDC source");
        }
        validateDefinition(definition, scope, true);
    }
}
