package io.yak.ops.plugin.task.datasync.metrics;

import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;

/** Collects a normalized execution metric snapshot for one execution. */
public interface ExecutionMetricsCollector {

    ExecutionSnapshot collect(ExecutionHandle handle) throws Exception;
}
