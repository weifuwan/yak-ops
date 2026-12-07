package io.yak.ops.plugin.task.datasync.pipeline;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/** Selects the compiler from the source execution profile. */
public final class PipelineCompilerResolver {

    private final List<PipelineCompiler> compilers =
            List.of(new OfflinePipelineCompiler(), new RealtimePipelineCompiler());

    public PipelineCompiler resolve(JsonNode definition) {
        return compilers.stream()
                .filter(compiler -> compiler.supports(definition))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported DATA_SYNC source type: "
                                + (definition == null ? "null" : definition.path("source").path("type").asText())));
    }
}
