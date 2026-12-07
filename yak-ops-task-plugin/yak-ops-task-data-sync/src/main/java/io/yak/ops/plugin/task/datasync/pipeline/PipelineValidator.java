package io.yak.ops.plugin.task.datasync.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

/** Routes validation to the offline JDBC or realtime CDC execution profile. */
public final class PipelineValidator {

    private final OfflinePipelineValidator offlineValidator = new OfflinePipelineValidator();
    private final RealtimePipelineValidator realtimeValidator = new RealtimePipelineValidator();

    public static int datasourceId(JsonNode endpoint) {
        return AbstractPipelineValidator.datasourceId(endpoint);
    }

    public void validate(JsonNode definition) {
        validate(definition, null);
    }

    public void validate(JsonNode definition, String scope) {
        String sourceType = definition == null ? "" : definition.path("source").path("type").asText();
        if ("jdbc".equalsIgnoreCase(sourceType)) {
            offlineValidator.validate(definition, scope);
        } else {
            realtimeValidator.validate(definition, scope);
        }
    }
}
