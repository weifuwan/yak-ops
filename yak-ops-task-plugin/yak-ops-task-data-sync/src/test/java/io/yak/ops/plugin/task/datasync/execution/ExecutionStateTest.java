package io.yak.ops.plugin.task.datasync.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.flink.api.common.JobStatus;
import org.junit.jupiter.api.Test;

class ExecutionStateTest {

    @Test
    void preservesCreatedStateUntilJobStartsRunning() {
        assertEquals(ExecutionState.CREATED, ExecutionState.from(null));
        assertEquals(ExecutionState.CREATED, ExecutionState.from(JobStatus.CREATED));
        assertEquals(ExecutionState.CREATED, ExecutionState.from(JobStatus.INITIALIZING));
        assertEquals(ExecutionState.RUNNING, ExecutionState.from(JobStatus.RUNNING));
    }

    @Test
    void distinguishesCancellationFromUnexpectedSuspension() {
        assertEquals(ExecutionState.CANCELED, ExecutionState.from(JobStatus.CANCELED));
        assertEquals(ExecutionState.FAILED, ExecutionState.from(JobStatus.SUSPENDED));
        assertEquals(ExecutionState.FAILED, ExecutionState.from(JobStatus.FAILED));
    }

    @Test
    void recognizesTerminalStates() {
        assertEquals(true, ExecutionState.FINISHED.isTerminal());
        assertEquals(true, ExecutionState.CANCELED.isTerminal());
        assertEquals(true, ExecutionState.FAILED.isTerminal());
        assertEquals(false, ExecutionState.CREATED.isTerminal());
        assertEquals(false, ExecutionState.RUNNING.isTerminal());
    }
}
