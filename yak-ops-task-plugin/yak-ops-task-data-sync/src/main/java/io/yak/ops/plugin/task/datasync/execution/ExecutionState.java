package io.yak.ops.plugin.task.datasync.execution;

import org.apache.flink.api.common.JobStatus;

/** Normalized lifecycle state for a CDC execution. */
public enum ExecutionState {

    CREATED,
    RUNNING,
    FINISHED,
    CANCELED,
    FAILED;

    public boolean isTerminal() {
        return this == FINISHED || this == CANCELED || this == FAILED;
    }

    public static ExecutionState from(JobStatus status) {
        if (status == null) {
            return CREATED;
        }
        switch (status) {
            case CREATED:
            case INITIALIZING:
                return CREATED;
            case RUNNING:
            case RESTARTING:
            case CANCELLING:
            case FAILING:
            case RECONCILING:
                return RUNNING;
            case FINISHED:
                return FINISHED;
            case CANCELED:
                return CANCELED;
            case SUSPENDED:
                // SUSPENDED is terminal but is not proof of an explicit user cancellation.
                return FAILED;
            case FAILED:
            default:
                return FAILED;
        }
    }
}
