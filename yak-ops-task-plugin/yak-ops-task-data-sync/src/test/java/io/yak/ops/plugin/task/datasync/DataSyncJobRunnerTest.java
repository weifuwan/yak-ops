package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.execution.ExecutionCoordinator;
import io.yak.ops.plugin.task.datasync.execution.JobRunner;

import org.junit.jupiter.api.Test;

class DataSyncJobRunnerTest {

    @Test
    void cancellationIsDelegatedToExecutionCoordinator() throws Exception {
        ExecutionCoordinator coordinator = mock(ExecutionCoordinator.class);
        JobRunner runner = new JobRunner(new TaskExecutionContext(), coordinator);

        runner.cancel();

        verify(coordinator).cancel();
    }

    @Test
    void cancelBeforeSubmitDoesNotStartFlink() throws Exception {
        ExecutionCoordinator coordinator = mock(ExecutionCoordinator.class);
        when(coordinator.isCancelRequested()).thenReturn(true);
        JobRunner runner = new JobRunner(new TaskExecutionContext(), coordinator);

        runner.execute(null, null, null);

        verify(coordinator).isCancelRequested();
    }

    @Test
    void cancellationStateIsExposedFromCoordinator() {
        ExecutionCoordinator coordinator = mock(ExecutionCoordinator.class);
        when(coordinator.isCancellationConfirmed()).thenReturn(true);
        JobRunner runner = new JobRunner(new TaskExecutionContext(), coordinator);

        assertTrue(runner.isCancellationConfirmed());
    }
}
