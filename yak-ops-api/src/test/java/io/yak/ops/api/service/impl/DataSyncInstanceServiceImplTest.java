package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.DataSyncType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSyncExecutionReportVO;
import io.yak.ops.api.vo.DataSyncExecutionStatsVO;
import io.yak.ops.api.vo.DataSyncInstanceActionResultVO;
import io.yak.ops.api.vo.DataSyncInstanceVO;
import io.yak.ops.api.vo.DataSyncTaskExecutionStateVO;
import io.yak.ops.common.enums.CommandType;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.model.DataSyncExecutionDailyRow;
import io.yak.ops.dao.model.DataSyncTaskWorkflowRow;
import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.plugin.task.datasync.DataSyncRuntimeOptions;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
class DataSyncInstanceServiceImplTest extends AbstractDataSyncServiceTest {

    @Test
    void executionStatsAggregateProjectScopedDailyStates() {
        DataSyncExecutionDailyRow success = dailyRow("2026-11-07", 0, 7, 3);
        DataSyncExecutionDailyRow failure = dailyRow("2026-11-07", 0, 6, 1);
        DataSyncExecutionDailyRow running = dailyRow("2026-11-07", 1, 1, 2);
        when(taskInstanceDao.queryDataSyncDailyExecution(eq(PROJECT_CODE), any(), any(), any()))
                .thenReturn(Arrays.asList(success, failure, running));

        DataSyncExecutionStatsVO result = instanceService.getExecutionStats(
                new User(), PROJECT_CODE, LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 7));

        assertEquals("2026-11-07", result.getStartDate());
        assertEquals("2026-11-07", result.getEndDate());
        assertEquals(2, result.getDays().size());
        assertEquals("OFFLINE", result.getDays().get(0).getSyncType());
        assertEquals(4, result.getDays().get(0).getExecutionCount());
        assertEquals(3, result.getDays().get(0).getSucceededCount());
        assertEquals(1, result.getDays().get(0).getFailedCount());
        assertEquals("REALTIME", result.getDays().get(1).getSyncType());
        assertEquals(2, result.getDays().get(1).getRunningCount());
        verify(projectService).checkProjectAndAuthThrowException(any(), eq(PROJECT_CODE), isNull());
    }

    @Test
    void executionStatsRejectInvalidDateRanges() {
        User user = new User();
        LocalDate end = LocalDate.of(2026, 11, 7);
        assertThrows(ServiceException.class,
                () -> instanceService.getExecutionStats(user, PROJECT_CODE, end, end.minusDays(1)));
        assertThrows(ServiceException.class,
                () -> instanceService.getExecutionStats(user, PROJECT_CODE, end.minusDays(90), end));
        verifyNoInteractions(taskInstanceDao);
    }

    @Test
    void instanceReportUsesProjectScopedTaskInstanceAndReturnsLatestSnapshot() {
        TaskInstance instance = TaskInstance.builder()
                .id(42)
                .taskType("DATA_SYNC")
                .projectCode(PROJECT_CODE)
                .taskCode(99L)
                .workflowInstanceId(7)
                .build();
        DataSyncExecutionReportDetail detail = DataSyncExecutionReportDetail.builder()
                .executionId("execution-1")
                .jobId("job-1")
                .executionState("RUNNING")
                .metricsState("AVAILABLE")
                .latestSnapshot(DataSyncExecutionMetrics.builder()
                        .readRecords(100L)
                        .committedRecords(80L)
                        .build())
                .build();
        when(taskInstanceDao.queryById(42)).thenReturn(instance);
        when(dataSyncExecutionReportService.getLatestReport(42)).thenReturn(detail);

        DataSyncExecutionReportVO result =
                instanceService.getInstanceReport(new User(), PROJECT_CODE, 42);

        assertEquals("execution-1", result.getExecutionId());
        assertEquals(100L, result.getLatestSnapshot().getReadRecords());
        assertEquals(80L, result.getLatestSnapshot().getCommittedRecords());
        verify(projectService).checkProjectAndAuthThrowException(any(), eq(PROJECT_CODE), isNull());
    }

    @Test
    void latestExecutionStatesUsesBatchQueriesAndReturnsEmptyHistoryRows() {
        User user = new User();
        DataSyncTaskWorkflowRow firstMapping = new DataSyncTaskWorkflowRow();
        firstMapping.setTaskCode(99L);
        firstMapping.setWorkflowCode(501L);
        DataSyncTaskWorkflowRow secondMapping = new DataSyncTaskWorkflowRow();
        secondMapping.setTaskCode(100L);
        secondMapping.setWorkflowCode(502L);

        TaskInstance taskInstance = TaskInstance.builder()
                .id(42)
                .taskCode(99L)
                .taskType("DATA_SYNC")
                .taskExecuteType(TaskExecuteType.STREAM)
                .host("worker-1")
                .projectCode(PROJECT_CODE)
                .taskDefinitionVersion(2)
                .workflowInstanceId(200)
                .state(TaskExecutionStatus.RUNNING_EXECUTION)
                .build();
        WorkflowInstance workflow = WorkflowInstance.builder()
                .id(200)
                .workflowDefinitionCode(501L)
                .projectCode(PROJECT_CODE)
                .state(WorkflowExecutionStatus.RUNNING_EXECUTION)
                .build();

        when(taskDefinitionDao.queryDataSyncWorkflowCodes(eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(Arrays.asList(99L, 100L))))
                .thenReturn(Arrays.asList(firstMapping, secondMapping));
        when(taskInstanceDao.queryLatestByTaskCodes(eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(Arrays.asList(99L, 100L)), isNull()))
                .thenReturn(Collections.singletonList(taskInstance));
        when(workflowInstanceDao.queryLatestByWorkflowDefinitionCodes(eq(PROJECT_CODE),
                eq(Arrays.asList(501L, 502L))))
                .thenReturn(Collections.singletonList(workflow));
        when(workflowInstanceDao.queryByIds(eq(Collections.singleton(200))))
                .thenReturn(Collections.singletonList(workflow));
//        String executionReport = "{\\"version\\":3}";
//        when(dataSyncExecutionReportService.getLatestExecutionReports(eq(Collections.singletonList(42))))
//                .thenReturn(Collections.singletonMap(42, executionReport));
        when(workflowDefinitionDao.queryByCodes(eq(Collections.singleton(501L))))
                .thenReturn(Collections.singletonList(onlineWorkflow(501L)));

        List<DataSyncTaskExecutionStateVO> result =
                instanceService.latestExecutionStates(user, PROJECT_CODE, Arrays.asList(99L, 100L));

        assertEquals(2, result.size());
        assertEquals("99", result.get(0).getTaskCode());
        assertEquals(200, result.get(0).getWorkflow().getId());
        assertEquals(501L, result.get(0).getWorkflow().getWorkflowDefinitionCode());
        assertEquals("42", result.get(0).getTaskInstance().getId());
        assertEquals(Collections.singletonList(DataSyncInstanceAction.STOP),
                result.get(0).getTaskInstance().getAvailableActions());
//        assertEquals(executionReport, result.get(0).getTaskInstance().getExecutionReport());
        assertEquals("100", result.get(1).getTaskCode());
        assertNull(result.get(1).getWorkflow());
        assertNull(result.get(1).getTaskInstance());

        verify(projectService).checkProjectAndAuthThrowException(any(), eq(PROJECT_CODE), isNull());
        verify(taskDefinitionDao).queryDataSyncWorkflowCodes(eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(Arrays.asList(99L, 100L)));
        verify(taskInstanceDao).queryLatestByTaskCodes(eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(Arrays.asList(99L, 100L)), isNull());
        verify(workflowInstanceDao).queryLatestByWorkflowDefinitionCodes(eq(PROJECT_CODE),
                eq(Arrays.asList(501L, 502L)));
        verify(dataSyncExecutionReportService)
                .getLatestExecutionReports(eq(Collections.singletonList(42)));
    }

    @Test
    void instanceSyncTypeFilterMapsRealtimeToStreamBeforePagination() {
        when(taskInstanceDao.queryDataSyncExecutionAttempts(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(TaskExecuteType.STREAM)))
                .thenReturn(new Page<>(1, 20));

        instanceService.listInstances(new User(), PROJECT_CODE, 1, 20, null, null, DataSyncType.REALTIME);

        verify(taskInstanceDao).queryDataSyncExecutionAttempts(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(TaskExecuteType.STREAM));
    }

    @Test
    void archivedTaskInstancesRemainQueryableByTaskCode() {
        TaskDefinition task = taskDefinition(99L);
        task.setFlag(Flag.NO);
        Page<TaskInstance> page = new Page<>(1, 20);
        page.setTotal(2);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(taskInstanceDao.queryDataSyncExecutionAttempts(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(99L), isNull(), isNull())).thenReturn(page);

        assertEquals(2, instanceService.listInstances(new User(), PROJECT_CODE, 1, 20, 99L, null, null).getTotal());
    }

    @Test
    void executionHistoryIncludesSupersededAttemptsButOnlyCurrentAttemptCanBeOperated() {
        TaskInstance previousAttempt = TaskInstance.builder()
                .id(41)
                .projectCode(PROJECT_CODE)
                .taskCode(99L)
                .taskType("DATA_SYNC")
                .taskDefinitionVersion(4)
                .workflowInstanceId(34)
                .name("order_sync")
                .taskExecuteType(TaskExecuteType.BATCH)
                .state(TaskExecutionStatus.KILL)
                .flag(Flag.NO)
                .build();
        TaskInstance currentAttempt = TaskInstance.builder()
                .id(42)
                .projectCode(PROJECT_CODE)
                .taskCode(99L)
                .taskType("DATA_SYNC")
                .taskDefinitionVersion(4)
                .workflowInstanceId(34)
                .name("order_sync")
                .taskExecuteType(TaskExecuteType.BATCH)
                .state(TaskExecutionStatus.SUCCESS)
                .flag(Flag.YES)
                .build();
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.SUCCESS);
        Page<TaskInstance> page = new Page<>(1, 20);
        page.setTotal(2);
        page.setRecords(Arrays.asList(currentAttempt, previousAttempt));
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(taskDefinition(99L));
        when(taskInstanceDao.queryDataSyncExecutionAttempts(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(99L), isNull(), eq(TaskExecuteType.BATCH))).thenReturn(page);
        when(workflowInstanceDao.queryByIds(eq(Collections.singleton(34))))
                .thenReturn(Collections.singletonList(workflow));
        when(workflowDefinitionDao.queryByCodes(eq(Collections.singleton(101L))))
                .thenReturn(Collections.singletonList(onlineWorkflow(101L)));
        when(dataSyncRecoveryPointDao.queryByTaskInstanceIds(eq(Arrays.asList(42, 41))))
                .thenReturn(Collections.emptyList());
        when(dataSyncExecutionReportService.getLatestExecutionReports(eq(Arrays.asList(42, 41))))
                .thenReturn(Collections.emptyMap());

        PageInfo<DataSyncInstanceVO> result = instanceService.listInstances(
                new User(), PROJECT_CODE, 1, 20, 99L, null, DataSyncType.OFFLINE);

        assertEquals(2, result.getTotal());
        assertEquals("42", result.getTotalList().get(0).getId());
        assertTrue(result.getTotalList().get(0).isCurrentAttempt());
        assertEquals(Collections.singletonList(DataSyncInstanceAction.RERUN),
                result.getTotalList().get(0).getAvailableActions());
        assertEquals("41", result.getTotalList().get(1).getId());
        assertFalse(result.getTotalList().get(1).isCurrentAttempt());
        assertTrue(result.getTotalList().get(1).getAvailableActions().isEmpty());
    }

    @Test
    void instanceReturnsOriginalExecutionStateAndSchedulerTrigger() {
        TaskInstance instance = taskInstance(42);
        instance.setState(TaskExecutionStatus.FORCED_SUCCESS);
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(34);
        workflow.setCommandType(CommandType.SCHEDULER);
        when(taskInstanceDao.queryById(42)).thenReturn(instance);
        when(workflowInstanceDao.queryByIds(Collections.singleton(34))).thenReturn(Collections.singletonList(workflow));

        assertEquals(TaskExecutionStatus.FORCED_SUCCESS,
                instanceService.getInstance(new User(), PROJECT_CODE, 42).getStatus());
        assertEquals("SCHEDULER", instanceService.getInstance(new User(), PROJECT_CODE, 42).getTriggerType());
    }

    @Test
    void instanceStatusFilterUsesTaskExecutionStatusCode() {
        when(taskInstanceDao.queryDataSyncExecutionAttempts(any(), eq(PROJECT_CODE),
                eq("DATA_SYNC"), isNull(), argThat(states -> states != null && states.length == 1
                        && states[0] == TaskExecutionStatus.DISPATCH.getCode()), isNull()))
                .thenReturn(new Page<>(1, 20));
        assertEquals(0, instanceService.listInstances(new User(), PROJECT_CODE, 1, 20,
                null, TaskExecutionStatus.DISPATCH, null).getTotal());
    }

    @Test
    void historicalInstanceDoesNotRequireLiveWorkflowRelation() {
        TaskInstance instance = new TaskInstance();
        instance.setId(42);
        instance.setProjectCode(PROJECT_CODE);
        instance.setTaskCode(99L);
        instance.setTaskType("DATA_SYNC");
        instance.setTaskDefinitionVersion(1);
        instance.setName("order_sync");
        instance.setState(TaskExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryById(42)).thenReturn(instance);

        assertEquals("42", instanceService.getInstance(new User(), PROJECT_CODE, 42).getId());
        assertEquals("order_sync", instanceService.getInstance(new User(), PROJECT_CODE, 42).getTaskName());

        verifyNoInteractions(workflowTaskRelationDao, workflowDefinitionDao);
    }

    @Test
    void latestActiveInstancesExcludeFaultToleranceState() {
        when(taskDefinitionDao.queryByCodes(any()))
                .thenReturn(Collections.singletonList(taskDefinition(99L)));
        when(taskInstanceDao.queryLatestByTaskCodes(eq(PROJECT_CODE), eq("DATA_SYNC"), any(), any()))
                .thenReturn(Collections.emptyList());

        instanceService.latestInstances(testUser(), PROJECT_CODE, Collections.singletonList(99L), true);

        verify(taskInstanceDao).queryLatestByTaskCodes(
                eq(PROJECT_CODE),
                eq("DATA_SYNC"),
                any(),
                argThat(states -> Arrays.equals(states, new int[]{
                        TaskExecutionStatus.SUBMITTED_SUCCESS.getCode(),
                        TaskExecutionStatus.DISPATCH.getCode(),
                        TaskExecutionStatus.RUNNING_EXECUTION.getCode(),
                        TaskExecutionStatus.DELAY_EXECUTION.getCode()})));
    }

    @Test
    void supersededExecutionAttemptCannotBeOperatedDirectly() {
        User user = testUser();
        TaskInstance previousAttempt = taskInstance(41);
        previousAttempt.setFlag(Flag.NO);
        previousAttempt.setTaskExecuteType(TaskExecuteType.BATCH);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(41)).thenReturn(previousAttempt);

        assertThrows(ServiceException.class, () -> instanceService.performInstanceAction(
                user, PROJECT_CODE, 41, DataSyncInstanceAction.RERUN, false));

        verify(taskDefinitionDao, never()).queryByCodeForUpdate(anyLong());
        verify(executorService, never()).controlWorkflowInstance(any(), anyInt(), any());
    }

    @Test
    void supersededValidAttemptCannotBeOperatedDirectly() {
        User user = testUser();
        TaskInstance previousAttempt = taskInstance(40);
        previousAttempt.setFlag(Flag.YES);
        previousAttempt.setCurrentAttempt(false);
        previousAttempt.setTaskExecuteType(TaskExecuteType.STREAM);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(40)).thenReturn(previousAttempt);

        assertThrows(ServiceException.class, () -> instanceService.performInstanceAction(
                user, PROJECT_CODE, 40, DataSyncInstanceAction.RERUN, false));

        verify(taskDefinitionDao, never()).queryByCodeForUpdate(anyLong());
        verify(executorService, never()).controlWorkflowInstance(any(), anyInt(), any());
    }

    @Test
    void stopRealtimeInstancePersistsTheSavepointBeforeReturning() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(null);
        when(taskInstanceService.stopTaskWithSavepoint(user, PROJECT_CODE, 42))
                .thenReturn("file:///yak-ops/savepoints/savepoint-42");
        when(dataSyncRecoveryPointDao.insertPending(any(DataSyncRecoveryPoint.class))).thenAnswer(invocation -> {
            DataSyncRecoveryPoint point = invocation.getArgument(0);
            point.setId(55L);
            return true;
        });
        when(dataSyncRecoveryPointDao.markAvailable(
                eq(55L), eq("file:///yak-ops/savepoints/savepoint-42"), any(),
                any(), any(), eq("LOCAL_MINICLUSTER"))).thenReturn(true);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, true);

        assertEquals(DataSyncInstanceAction.STOP, result.getAction());
        assertEquals(42, result.getSourceInstanceId());
        verify(projectService).checkHasProjectWritePermissionThrowException(user, PROJECT_CODE);
        verify(taskInstanceService).stopTaskWithSavepoint(user, PROJECT_CODE, 42);
        verify(dataSyncRecoveryPointDao).insertPending(argThat(point ->
                "CREATING".equals(point.getState())
                        && "SAVEPOINT".equals(point.getRecoveryType())
                        && point.getRecoveryPointId() != null
                        && point.getTaskInstanceId() == 42));
        verify(dataSyncRecoveryPointDao).markAvailable(
                eq(55L), eq("file:///yak-ops/savepoints/savepoint-42"), any(),
                any(), any(), eq("LOCAL_MINICLUSTER"));
    }

    @Test
    void stopRealtimeInstanceWithoutSavepointCancelsTaskAndPreservesExistingCheckpoint() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        DataSyncRecoveryPoint checkpoint = availableCheckpoint(57L);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(checkpoint);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, false);

        assertEquals(DataSyncInstanceAction.STOP, result.getAction());
        verify(taskInstanceService).cancelStreamingDataSyncTask(user, PROJECT_CODE, 42);
        verify(taskInstanceService, never()).stopTaskWithSavepoint(user, PROJECT_CODE, 42);
        verify(dataSyncRecoveryPointDao, never()).insertPending(any(DataSyncRecoveryPoint.class));
        verify(dataSyncRecoveryPointDao, never()).markAllAvailableSuperseded(42);
        assertEquals("AVAILABLE", checkpoint.getState());
    }

    @Test
    void stopWithoutSavepointDoesNotCancelWhileAnotherSavepointIsBeingCreated() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        DataSyncRecoveryPoint pending = availableRecoveryPoint(55L);
        pending.setState("CREATING");
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(availableCheckpoint(57L));
        when(dataSyncRecoveryPointDao.queryCreatingByTaskInstanceId(42)).thenReturn(pending);

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, false));

        verify(taskInstanceService, never()).cancelStreamingDataSyncTask(user, PROJECT_CODE, 42);
        verify(dataSyncRecoveryPointDao, never()).insertPending(any(DataSyncRecoveryPoint.class));
    }

    @Test
    void retriesSavepointMetadataPersistenceAfterATransientFailure() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(null);
        when(dataSyncRecoveryPointDao.insertPending(any(DataSyncRecoveryPoint.class))).thenAnswer(invocation -> {
            DataSyncRecoveryPoint point = invocation.getArgument(0);
            point.setId(55L);
            return true;
        });
        when(taskInstanceService.stopTaskWithSavepoint(user, PROJECT_CODE, 42))
                .thenReturn("file:///yak-ops/savepoints/savepoint-42");
        when(dataSyncRecoveryPointDao.markAvailable(
                eq(55L), eq("file:///yak-ops/savepoints/savepoint-42"), any(),
                any(), any(), eq("LOCAL_MINICLUSTER"))).thenReturn(false, true);

        instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, true);

        verify(dataSyncRecoveryPointDao, times(2)).markAvailable(
                eq(55L), eq("file:///yak-ops/savepoints/savepoint-42"), any(),
                any(), any(), eq("LOCAL_MINICLUSTER"));
        verify(dataSyncRecoveryPointDao, never()).markFailed(55L);
    }

    @Test
    void failedStopKeepsAFailedRecoveryPointForAuditAndRetry() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(null);
        when(dataSyncRecoveryPointDao.insertPending(any(DataSyncRecoveryPoint.class))).thenAnswer(invocation -> {
            DataSyncRecoveryPoint point = invocation.getArgument(0);
            point.setId(56L);
            return true;
        });
        when(taskInstanceService.stopTaskWithSavepoint(user, PROJECT_CODE, 42))
                .thenThrow(new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "worker stop failed"));
        when(dataSyncRecoveryPointDao.markFailed(56L)).thenReturn(true);

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, true));

        verify(dataSyncRecoveryPointDao).markFailed(56L);
    }

    @Test
    void retryingStopReturnsExistingRecoveryPointWithoutStoppingTwice() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        DataSyncRecoveryPoint point = availableRecoveryPoint(55L);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(point);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, true);

        assertEquals(DataSyncInstanceAction.STOP, result.getAction());
        verifyNoInteractions(taskInstanceService);
        verify(dataSyncRecoveryPointDao, never()).insertPending(any(DataSyncRecoveryPoint.class));
    }

    @Test
    void offlineTaskCannotResumeEvenWhenSavepointExists() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.KILL);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.STOP);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow(101L, 99L)));
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(availableRecoveryPoint(55L));

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RESUME, true));

        verifyNoInteractions(executorService, taskInstanceService);
    }

    @Test
    void offlineFailedTaskCannotRecoverOrRerun() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.FAILURE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILURE);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow(101L, 99L)));
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(availableCheckpoint(57L));

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE, true));
        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RERUN, true));

        verifyNoInteractions(executorService, taskInstanceService);
    }

    @Test
    void offlineRunningTaskCanStillBeStopped() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow(101L, 99L)));
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(null);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, false);

        assertEquals(DataSyncInstanceAction.STOP, result.getAction());
        verify(taskInstanceService).cancelStreamingDataSyncTask(user, PROJECT_CODE, 42);
        verifyNoInteractions(executorService);
    }

    @Test
    void resumeUsesPinnedWorkflowVersionAndMarksSavepointUsed() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.KILL);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.STOP);
        DataSyncRecoveryPoint point = availableRecoveryPoint(55L);
        WorkflowDefinition definition = workflowVersion(5);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any(int[].class)))
                .thenReturn(Collections.emptyList());
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(point);
        when(workflowDefinitionService.queryWorkflowDefinitionThrowExceptionIfNotFound(101L, 5))
                .thenReturn(definition);
        when(executorService.triggerDataSyncWorkflowInstance(
                eq(user), eq(PROJECT_CODE), eq(workflow), eq(definition), any()))
                .thenReturn(99);
        when(dataSyncRecoveryPointDao.markUsed(55L, 99)).thenReturn(true);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RESUME, true);

        assertEquals(99, result.getNewWorkflowInstanceId());
        verify(executorService).triggerDataSyncWorkflowInstance(
                eq(user),
                eq(PROJECT_CODE),
                eq(workflow),
                eq(definition),
                argThat(params -> "file:///yak-ops/savepoints/savepoint-42"
                        .equals(params.get(DataSyncRuntimeOptions.RESTORE_PATH))
                        && point.getRecoveryPointId().equals(params.get(DataSyncRuntimeOptions.RECOVERY_POINT_ID))));
        verify(dataSyncRecoveryPointDao).markUsed(55L, 99);
    }

    @Test
    void rerunUsesLatestPublishedVersionAndSupersedesOldSavepoint() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.KILL);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.STOP);
        DataSyncRecoveryPoint point = availableRecoveryPoint(55L);
        WorkflowDefinition definition = onlineWorkflow(101L);
        definition.setVersion(6);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any(int[].class)))
                .thenReturn(Collections.emptyList());
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(point);
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(definition));
        when(executorService.triggerDataSyncWorkflowInstance(
                eq(user), eq(PROJECT_CODE), eq(workflow), eq(definition), any()))
                .thenReturn(100);
        when(dataSyncRecoveryPointDao.markAllAvailableSuperseded(42)).thenReturn(true);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RERUN, true);

        assertEquals(100, result.getNewWorkflowInstanceId());
        verify(executorService).triggerDataSyncWorkflowInstance(
                eq(user), eq(PROJECT_CODE), eq(workflow), eq(definition),
                argThat(Map::isEmpty));
        verify(dataSyncRecoveryPointDao).markAllAvailableSuperseded(42);
        verify(dataSyncRecoveryPointDao, never()).markUsed(anyLong(), anyInt());
    }

    @Test
    void recoverFailureUsesLatestCheckpointAndLinksTheNewExecution() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.NEED_FAULT_TOLERANCE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILURE);
        DataSyncRecoveryPoint point = availableCheckpoint(57L);
        WorkflowDefinition definition = workflowVersion(5);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any(int[].class)))
                .thenReturn(Collections.emptyList());
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(point);
        when(workflowDefinitionService.queryWorkflowDefinitionThrowExceptionIfNotFound(101L, 5))
                .thenReturn(definition);
        when(executorService.triggerDataSyncWorkflowInstance(
                eq(user), eq(PROJECT_CODE), eq(workflow), eq(definition), any()))
                .thenReturn(101);
        when(dataSyncRecoveryPointDao.markUsed(57L, 101)).thenReturn(true);
        when(dataSyncRecoveryPointDao.markAllAvailableSuperseded(42)).thenReturn(true);

        DataSyncInstanceActionResultVO result =
                instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE, true);

        assertEquals(101, result.getNewWorkflowInstanceId());
        verify(executorService).triggerDataSyncWorkflowInstance(
                eq(user),
                eq(PROJECT_CODE),
                eq(workflow),
                eq(definition),
                argThat(params -> "file:///yak-ops/checkpoints/chk-12"
                        .equals(params.get(DataSyncRuntimeOptions.RESTORE_PATH))
                        && point.getRecoveryPointId().equals(params.get(DataSyncRuntimeOptions.RECOVERY_POINT_ID))));
        verify(dataSyncRecoveryPointDao).markUsed(57L, 101);
        verify(dataSyncRecoveryPointDao).markAllAvailableSuperseded(42);
    }

    @Test
    void failoverBlocksManualRecoveryEvenWhenSavepointExists() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.NEED_FAULT_TOLERANCE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILOVER);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(availableRecoveryPoint(55L));

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE, true));

        verifyNoInteractions(executorService, taskInstanceService);
    }

    @Test
    void failureRecoveryIsRejectedWhenNoSavepointExists() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.FAILURE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILURE);
        when(taskInstanceDao.queryByIdForUpdateWithAttempt(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(null);

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE, true));

        verifyNoInteractions(executorService);
    }

    @Test
    void runningStreamInstanceOnlyOffersStop() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.STOP),
                instanceActions(task, workflow, ReleaseState.ONLINE, false));
    }

    @Test
    void stoppedStreamInstanceOffersResumeOnlyWhenRecoveryPointExists() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.KILL);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.STOP);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.RERUN),
                instanceActions(task, workflow, ReleaseState.ONLINE, false));
        assertEquals(Arrays.asList(DataSyncInstanceAction.RESUME, DataSyncInstanceAction.RERUN),
                instanceActions(task, workflow, ReleaseState.ONLINE, true));
    }

    @Test
    void failedStreamInstanceRequiresRecoveryPointForFailureRecovery() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.FAILURE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILURE);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.RERUN),
                instanceActions(task, workflow, ReleaseState.ONLINE, false));
        assertEquals(Arrays.asList(DataSyncInstanceAction.RECOVER_FAILURE, DataSyncInstanceAction.RERUN),
                instanceActions(task, workflow, ReleaseState.ONLINE, true));
    }

    @Test
    void faultToleranceStateIsNotActiveAndCannotBeManuallyOperatedDuringFailover() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.NEED_FAULT_TOLERANCE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILOVER);

        assertFalse(TaskExecutionStatus.NEED_FAULT_TOLERANCE.shouldFailover());
        assertTrue(instanceActions(task, workflow, ReleaseState.ONLINE, true).isEmpty());
    }

    @Test
    void faultToleranceStateCanRecoverAfterWorkflowFailureIsFinal() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.NEED_FAULT_TOLERANCE);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.FAILURE);

        assertEquals(Arrays.asList(DataSyncInstanceAction.RECOVER_FAILURE, DataSyncInstanceAction.RERUN),
                instanceActions(task, workflow, ReleaseState.ONLINE, true));
    }

    @Test
    void offlineBatchFailedInstanceOnlyOffersRerun() {
        TaskInstance task = taskInstance(42);
        task.setTaskExecuteType(TaskExecuteType.BATCH);
        task.setState(TaskExecutionStatus.FAILURE);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.RERUN),
                instanceActions(task, actionWorkflow(34, WorkflowExecutionStatus.FAILURE), ReleaseState.ONLINE, false));
    }

    @Test
    void offlineBatchStoppedInstanceOnlyOffersRerun() {
        TaskInstance task = taskInstance(42);
        task.setTaskExecuteType(TaskExecuteType.BATCH);
        task.setState(TaskExecutionStatus.KILL);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.RERUN),
                instanceActions(task, actionWorkflow(34, WorkflowExecutionStatus.STOP), ReleaseState.ONLINE, false));
        assertEquals(Collections.singletonList(DataSyncInstanceAction.RERUN),
                instanceActions(task, actionWorkflow(34, WorkflowExecutionStatus.PAUSE), ReleaseState.ONLINE, false));
    }

    @Test
    void offlineBatchRunningInstanceOnlyOffersStop() {
        TaskInstance task = taskInstance(42);
        task.setTaskExecuteType(TaskExecuteType.BATCH);
        task.setState(TaskExecutionStatus.RUNNING_EXECUTION);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.STOP),
                instanceActions(task, actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION),
                        ReleaseState.ONLINE, false));
    }

    @Test
    void offlineStoppedStreamInstanceCannotResumeOrRerunEvenWithRecoveryPoint() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.KILL);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.STOP);

        assertTrue(instanceActions(task, workflow, ReleaseState.OFFLINE, true).isEmpty());
        assertTrue(instanceActions(task, workflow, null, true).isEmpty());
    }

    @Test
    void offlineRunningStreamInstanceCanStillBeStopped() {
        TaskInstance task = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);

        assertEquals(Collections.singletonList(DataSyncInstanceAction.STOP),
                instanceActions(task, workflow, ReleaseState.OFFLINE, false));
    }

    @Test
    void offlineBatchInstanceCannotResumeOrRecoverFailure() {
        TaskInstance task = taskInstance(42);
        task.setTaskExecuteType(TaskExecuteType.BATCH);
        task.setState(TaskExecutionStatus.FAILURE);

        assertTrue(instanceActions(task, actionWorkflow(34, WorkflowExecutionStatus.FAILURE),
                ReleaseState.OFFLINE, false).isEmpty());
    }

    private List<DataSyncInstanceAction> instanceActions(
            TaskInstance task, WorkflowInstance workflow, ReleaseState releaseState, boolean recoveryPointAvailable) {
        WorkflowDefinition definition = workflow(101L, 99L);
        definition.setReleaseState(releaseState);
        when(taskInstanceDao.queryById(42)).thenReturn(task);
        when(taskInstanceDao.queryByWorkflowInstanceIdAndTaskCode(
                task.getWorkflowInstanceId(), task.getTaskCode())).thenReturn(task);
        when(workflowInstanceDao.queryByIds(Collections.singleton(workflow.getId())))
                .thenReturn(Collections.singletonList(workflow));
        when(workflowDefinitionDao.queryByCodes(Collections.singleton(101L)))
                .thenReturn(Collections.singletonList(definition));
        when(dataSyncRecoveryPointDao.queryByTaskInstanceIds(Collections.singletonList(42)))
                .thenReturn(recoveryPointAvailable
                        ? Collections.singletonList(availableCheckpoint(57L))
                        : Collections.emptyList());
        when(dataSyncExecutionReportService.getLatestExecutionReports(Collections.singletonList(42)))
                .thenReturn(Collections.emptyMap());

        return instanceService.getInstance(testUser(), PROJECT_CODE, 42).getAvailableActions();
    }

}
