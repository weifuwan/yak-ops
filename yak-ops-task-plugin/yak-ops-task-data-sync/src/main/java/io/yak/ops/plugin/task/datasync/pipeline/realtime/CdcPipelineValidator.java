package io.yak.ops.plugin.task.datasync.pipeline.realtime;

import io.yak.ops.plugin.task.datasync.pipeline.common.CommonPipelineValidator;
import io.yak.ops.plugin.task.datasync.pipeline.common.SourceType;

import com.fasterxml.jackson.databind.JsonNode;

/** Validates MySQL and PostgreSQL CDC source definitions. */
public final class CdcPipelineValidator {

    private final CommonPipelineValidator common = new CommonPipelineValidator();

    public void validate(JsonNode definition, String scope) {
        String sourceType = definition == null
                ? ""
                : definition.path("source").path("type").asText();

        SourceType profile;
        if ("mysql".equalsIgnoreCase(sourceType)) {
            profile = SourceType.MYSQL_CDC;
        } else if ("postgres".equalsIgnoreCase(sourceType)) {
            profile = SourceType.POSTGRES_CDC;
        } else {
            throw new IllegalArgumentException(
                    "Realtime synchronization requires a MySQL or PostgreSQL CDC source");
        }
        common.validateDefinition(definition, scope, profile);
    }
}
