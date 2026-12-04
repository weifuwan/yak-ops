package io.yak.ops.plugin.task.datasync.execution;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared execution lifecycle rules.
 *
 * <p>Concrete implementations own the runtime-specific resources; this class only enforces
 * validation and idempotent release.
 */
public abstract class AbstractExecutionService implements ExecutionService {

    private final Set<String> releasedExecutions = ConcurrentHashMap.newKeySet();

    @Override
    public final ExecutionHandle submit(
                                                FlinkPipelineExecution execution, String executionId,
                                                int taskInstanceId, String restorePath) throws Exception {
        if (execution == null || executionId == null || executionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Execution and executionId are required");
        }
        if (taskInstanceId <= 0) {
            throw new IllegalArgumentException("taskInstanceId must be positive");
        }
        releasedExecutions.remove(executionId);
        return doSubmit(execution, executionId, taskInstanceId, restorePath);
    }

    @Override
    public final ExecutionState queryState(ExecutionHandle handle) throws Exception {
        requireActive(handle);
        return doQueryState(handle);
    }

    @Override
    public final RecoveryPointSnapshot getLatestCompletedCheckpoint(ExecutionHandle handle)
            throws Exception {
        requireActive(handle);
        return doGetLatestCompletedCheckpoint(handle);
    }

    @Override
    public final void cancel(ExecutionHandle handle) throws Exception {
        if (handle == null || releasedExecutions.contains(handle.getExecutionId())) {
            return;
        }
        doCancel(handle);
    }

    @Override
    public final String triggerSavepoint(ExecutionHandle handle) throws Exception {
        requireActive(handle);
        return doTriggerSavepoint(handle);
    }

    @Override
    public final String stopWithSavepoint(ExecutionHandle handle) throws Exception {
        requireActive(handle);
        return doStopWithSavepoint(handle);
    }

    @Override
    public final void release(ExecutionHandle handle) throws Exception {
        if (handle == null || !releasedExecutions.add(handle.getExecutionId())) {
            return;
        }
        try {
            doRelease(handle);
        } catch (Exception exception) {
            releasedExecutions.remove(handle.getExecutionId());
            throw exception;
        }
    }

    protected abstract ExecutionHandle doSubmit(
                                                        FlinkPipelineExecution execution, String executionId,
                                                        int taskInstanceId, String restorePath) throws Exception;

    protected abstract String doTriggerSavepoint(ExecutionHandle handle) throws Exception;

    protected abstract String doStopWithSavepoint(ExecutionHandle handle) throws Exception;

    protected abstract ExecutionState doQueryState(ExecutionHandle handle) throws Exception;

    protected abstract RecoveryPointSnapshot doGetLatestCompletedCheckpoint(
                                                                                    ExecutionHandle handle) throws Exception;

    protected abstract void doCancel(ExecutionHandle handle) throws Exception;

    protected abstract void doRelease(ExecutionHandle handle) throws Exception;

    private void requireActive(ExecutionHandle handle) {
        if (handle == null || releasedExecutions.contains(handle.getExecutionId())) {
            throw new IllegalStateException("CDC execution is not active");
        }
    }
}
