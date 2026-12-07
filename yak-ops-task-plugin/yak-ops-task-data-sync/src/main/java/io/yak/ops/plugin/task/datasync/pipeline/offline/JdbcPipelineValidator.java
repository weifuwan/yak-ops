package io.yak.ops.plugin.task.datasync.pipeline.offline;

import io.yak.ops.plugin.task.datasync.pipeline.common.CommonPipelineValidator;
import io.yak.ops.plugin.task.datasync.pipeline.common.SourceType;

import com.fasterxml.jackson.databind.JsonNode;

/** Validates bounded JDBC source definitions. */
public final class JdbcPipelineValidator {

    private final CommonPipelineValidator common = new CommonPipelineValidator();

    public void validate(JsonNode definition, String scope) {
        if (definition == null
                || !"jdbc".equalsIgnoreCase(definition.path("source").path("type").asText())) {
            throw new IllegalArgumentException("Offline synchronization requires a JDBC source");
        }
        common.validateDefinition(definition, scope, SourceType.JDBC);
    }
}
