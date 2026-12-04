package io.yak.ops.plugin.task.datasync.metrics;

import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;

/** Collects a normalized CDC metric snapshot for one execution. */
public interface MetricsService {

    ExecutionSnapshot collect(ExecutionHandle handle) throws Exception;
}
