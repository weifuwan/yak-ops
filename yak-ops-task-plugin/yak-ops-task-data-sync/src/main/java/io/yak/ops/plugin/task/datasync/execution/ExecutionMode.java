package io.yak.ops.plugin.task.datasync.execution;

/** Execution mode derived from the persisted Flink CDC Pipeline runtime-mode. */
public enum ExecutionMode {
    STREAMING,
    BATCH;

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
