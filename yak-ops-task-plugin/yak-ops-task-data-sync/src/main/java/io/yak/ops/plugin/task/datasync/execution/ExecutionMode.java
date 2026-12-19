package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Strategy;

import java.util.Map;

/** Execution mode derived from the persisted Flink CDC Pipeline runtime-mode. */
public enum ExecutionMode {
    STREAMING,
    BATCH;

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
        if (runtimeMode == null || runtimeMode.trim().isEmpty()
                || "STREAMING".equalsIgnoreCase(runtimeMode.trim())) {
            return STREAMING;
        }
        if ("BATCH".equalsIgnoreCase(runtimeMode.trim())) {
            return BATCH;
        }
        throw new IllegalArgumentException("Unsupported DATA_SYNC execution.runtime-mode: " + runtimeMode);
    }

    public boolean isStreaming() {
        return this == STREAMING;
    }
}
