package io.yak.ops.plugin.task.datasync.execution;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

/** Owns the lifecycle of one Flink CDC execution. */
public interface ExecutionService {

    default ExecutionHandle submit(
                                           FlinkPipelineExecution execution, String executionId, int taskInstanceId) throws Exception {
        return submit(execution, executionId, taskInstanceId, null);
    }

    ExecutionHandle submit(
            FlinkPipelineExecution execution, String executionId,
            int taskInstanceId, String restorePath) throws Exception;

    default ExecutionHandle submit(
            FlinkPipelineExecution execution,
            String executionId,
            int taskInstanceId,
            String restorePath,
            ExecutionMode executionMode) throws Exception {
        return submit(execution, executionId, taskInstanceId, restorePath);
    }

    ExecutionState queryState(ExecutionHandle handle) throws Exception;

    /** True only when the Flink job and every vertex subtask are RUNNING. */
    boolean areAllTasksRunning(ExecutionHandle handle) throws Exception;

    /** Returns the latest completed, externally-restorable Flink checkpoint, if one exists. */
    RecoveryPointSnapshot getLatestCompletedCheckpoint(ExecutionHandle handle) throws Exception;

    void cancel(ExecutionHandle handle) throws Exception;

    String triggerSavepoint(ExecutionHandle handle) throws Exception;

    String stopWithSavepoint(ExecutionHandle handle) throws Exception;

    /**
     * Releases all resources for an execution. Implementations must make this operation
     * idempotent and allow a retry when a previous release attempt failed partially.
     */
    void release(ExecutionHandle handle) throws Exception;
}
