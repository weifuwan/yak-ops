package io.yak.ops.plugin.task.datasync.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

/** Validates bounded JDBC source pipelines without CDC schema-evolution settings. */
public final class OfflinePipelineValidator extends AbstractPipelineValidator {

    public void validate(JsonNode definition, String scope) {
        if (definition == null
                || !"jdbc".equalsIgnoreCase(definition.path("source").path("type").asText())) {
            throw new IllegalArgumentException("Offline synchronization requires a JDBC source");
        }
        validateDefinition(definition, scope, false);
    }
}
