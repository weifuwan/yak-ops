package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Strategy;

import org.apache.flink.cdc.common.pipeline.PipelineOptions;

import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/** Execution mode derived from the persisted Flink CDC Pipeline runtime-mode. */
public enum ExecutionMode {
    STREAMING(TaskExecuteType.STREAM),
    BATCH(TaskExecuteType.BATCH);

    private final TaskExecuteType taskType;

    ExecutionMode(TaskExecuteType taskType) {
        this.taskType = taskType;
    }

    public TaskExecuteType taskType() {
        return taskType;
    }

    public static ExecutionMode fromPipeline(JsonNode pipeline) {
        if (pipeline == null || !pipeline.isObject()) {
            throw new IllegalArgumentException("pipeline: object required");
        }
        String key = PipelineOptions.PIPELINE_EXECUTION_RUNTIME_MODE.key();
        JsonNode setting = pipeline.get(key);
        if (setting == null) {
            return fromRuntimeMode(PipelineOptions.PIPELINE_EXECUTION_RUNTIME_MODE.defaultValue().name());
        }
        if (!setting.isTextual() || setting.asText().trim().isEmpty()) {
            throw new IllegalArgumentException(key + ": non-empty string required");
        }
        return fromRuntimeMode(setting.asText());
    }

    private static final Map<Strategy, String> STARTUP_MODES = Map.of(
            Strategy.FULL, "snapshot",
            Strategy.FULL_INCREMENTAL, "initial",
            Strategy.INCREMENTAL, "latest-offset");

    public static String startupMode(Strategy strategy) {
        return STARTUP_MODES.get(strategy);
    }

    public static Strategy strategy(String startupMode) {
        for (Map.Entry<Strategy, String> entry : STARTUP_MODES.entrySet()) {
            if (entry.getValue().equalsIgnoreCase(startupMode)) return entry.getKey();
        }
        throw new IllegalArgumentException("source.scan.startup.mode: unsupported value");
    }

    public static ExecutionMode forStrategy(Strategy strategy) {
        if (strategy == Strategy.FULL) return BATCH;
        return STREAMING;
    }

    /**
     * Resolves the pipeline runtime mode. An omitted value follows the Flink CDC
     * streaming default; validation still rejects unsupported non-empty values.
     */
    public static ExecutionMode fromRuntimeMode(String runtimeMode) {
        if (runtimeMode == null || runtimeMode.trim().isEmpty()) {
            return STREAMING;
        }
        try {
            return valueOf(runtimeMode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Unsupported DATA_SYNC execution.runtime-mode: " + runtimeMode, error);
        }
    }

    public boolean isStreaming() {
        return this == STREAMING;
    }
}
