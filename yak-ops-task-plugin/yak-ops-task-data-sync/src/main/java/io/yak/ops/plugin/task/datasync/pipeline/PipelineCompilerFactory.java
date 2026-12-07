package io.yak.ops.plugin.task.datasync.pipeline;

import io.yak.ops.plugin.task.datasync.pipeline.offline.JdbcPipelineCompiler;
import io.yak.ops.plugin.task.datasync.pipeline.realtime.CdcPipelineCompiler;

import com.fasterxml.jackson.databind.JsonNode;

/** Selects the offline JDBC or realtime CDC compiler from the source connector. */
public final class PipelineCompilerFactory {

    private final PipelineCompiler jdbcCompiler = new JdbcPipelineCompiler();
    private final PipelineCompiler cdcCompiler = new CdcPipelineCompiler();

    public PipelineCompiler resolve(JsonNode definition) {
        String sourceType = definition == null
                ? ""
                : definition.path("source").path("type").asText();

        if ("jdbc".equalsIgnoreCase(sourceType)) {
            return jdbcCompiler;
        }
        if ("mysql".equalsIgnoreCase(sourceType) || "postgres".equalsIgnoreCase(sourceType)) {
            return cdcCompiler;
        }
        throw new IllegalArgumentException("Unsupported DATA_SYNC source type: " + sourceType);
    }
}
