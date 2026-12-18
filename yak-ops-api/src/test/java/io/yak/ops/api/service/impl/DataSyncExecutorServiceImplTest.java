package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.ExecuteType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.TaskInstanceService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.model.WorkflowInstanceSummaryDto;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;

import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataSyncExecutorServiceImplTest {

    @InjectMocks
    private DataSyncExecutorServiceImpl executor;

    @Mock
    private TaskInstanceService taskInstanceService;

    @Mock
    private DataSyncRecoveryPointDao recoveryPointDao;

    @Mock
    private DataSyncExecutionReportService executionReportService;

    @Mock
    private WorkflowDefinitionService workflowDefinitionService;

    @Mock
    private WorkflowInstanceDao workflowInstanceDao;

    @Mock
    private ExecutorService executorService;

    @Test
    void offlineRerunRejectsAnotherActiveWorkflowInstance() {
        User user = new User();
        TaskInstance taskInstance = offlineInstance();
        WorkflowInstance sourceWorkflow = workflow(34);
        WorkflowInstanceSummaryDto activeWorkflow = new WorkflowInstanceSummaryDto();
        activeWorkflow.setId(99);
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                eq(101L), eq(WorkflowExecutionStatus.NOT_TERMINAL_STATES)))
                .thenReturn(Collections.singletonList(activeWorkflow));

        ServiceException error = assertThrows(ServiceException.class,
                () -> executor.execute(user, taskInstance, sourceWorkflow, null, null,
                        DataSyncInstanceAction.RERUN, false));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verify(executorService, never()).controlWorkflowInstance(any(), anyInt(), any());
    }

    @Test
    void offlineResumeIsRejected() {
        ServiceException error = assertThrows(ServiceException.class,
                () -> executor.execute(new User(), offlineInstance(), workflow(34), null, null,
                        DataSyncInstanceAction.RESUME, false));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verify(executorService, never()).controlWorkflowInstance(any(), anyInt(), any());
    }

    @Test
    void offlineFailureRecoveryIsRejected() {
        ServiceException error = assertThrows(ServiceException.class,
                () -> executor.execute(new User(), offlineInstance(), workflow(34), null, null,
                        DataSyncInstanceAction.RECOVER_FAILURE, false));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verify(executorService, never()).controlWorkflowInstance(any(), anyInt(), any());
    }

    @Test
    void offlineRerunUsesRepeatRunningWithoutRecoveryPoint() {
        User user = new User();
        TaskInstance taskInstance = offlineInstance();
        WorkflowInstance sourceWorkflow = workflow(34);
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                eq(101L), eq(WorkflowExecutionStatus.NOT_TERMINAL_STATES)))
                .thenReturn(Collections.emptyList());

        executor.execute(user, taskInstance, sourceWorkflow, null, null,
                DataSyncInstanceAction.RERUN, false);

        verify(executorService).controlWorkflowInstance(user, 34, ExecuteType.REPEAT_RUNNING);
    }

    private static TaskInstance offlineInstance() {
        TaskInstance instance = new TaskInstance();
        instance.setId(42);
        instance.setTaskExecuteType(TaskExecuteType.BATCH);
        return instance;
    }

    private static WorkflowInstance workflow(int id) {
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(id);
        workflow.setWorkflowDefinitionCode(101L);
        return workflow;
    }
}
