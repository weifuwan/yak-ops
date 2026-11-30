package io.yak.ops.plugin.task.datasync.execution;

/** Execution mode derived from the persisted Flink CDC Pipeline runtime-mode. */
public enum DataSyncExecutionMode {
    STREAMING,
    BATCH;

    public static DataSyncExecutionMode fromRuntimeMode(String runtimeMode) {
        if ("STREAMING".equalsIgnoreCase(runtimeMode)) {
            return STREAMING;
        }
        if ("BATCH".equalsIgnoreCase(runtimeMode)) {
            return BATCH;
        }
        throw new IllegalArgumentException("Unsupported DATA_SYNC execution.runtime-mode: " + runtimeMode);
    }

    public boolean isStreaming() {
        return this == STREAMING;
    }
}
