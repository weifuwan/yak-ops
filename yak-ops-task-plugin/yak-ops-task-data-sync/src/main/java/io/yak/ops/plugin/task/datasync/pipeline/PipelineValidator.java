package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.datasync.pipeline.common.CommonPipelineValidator;
import io.yak.ops.plugin.task.datasync.pipeline.offline.JdbcPipelineValidator;
import io.yak.ops.plugin.task.datasync.pipeline.realtime.CdcPipelineValidator;

import com.fasterxml.jackson.databind.JsonNode;

/** Routes validation to the JDBC or CDC source profile. */
public final class PipelineValidator {

    private final JdbcPipelineValidator jdbcValidator = new JdbcPipelineValidator();
    private final CdcPipelineValidator cdcValidator = new CdcPipelineValidator();

    public static int datasourceId(JsonNode endpoint) {
        return CommonPipelineValidator.datasourceId(endpoint);
    }

    public void validate(JsonNode definition) {
        validate(definition, null);
    }

    public void validate(JsonNode definition, String scope) {
        String sourceType = definition == null
                ? ""
                : definition.path("source").path("type").asText();
        if ("jdbc".equalsIgnoreCase(sourceType)) {
            jdbcValidator.validate(definition, scope);
            return;
        }
        cdcValidator.validate(definition, scope);
    }
}
