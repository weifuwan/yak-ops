package io.yak.ops.plugin.task.datasync.metrics;

import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;

import java.io.IOException;

/** Collects a point-in-time metric snapshot for one Flink execution. */
public interface ExecutionMetricsCollector {

    ExecutionSnapshot collect(ExecutionHandle handle) throws IOException, InterruptedException;

    /** Collects the terminal counters for one batch execution. */
    default ExecutionSnapshot collectFinalBatch(ExecutionHandle handle)
            throws IOException, InterruptedException {
        return collect(handle);
    }
}
