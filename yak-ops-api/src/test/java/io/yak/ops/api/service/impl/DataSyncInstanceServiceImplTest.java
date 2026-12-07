package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import io.yak.ops.api.dto.datasync.DataSyncPublishRequest;
import io.yak.ops.api.dto.datasync.DataSyncTaskRequest;
import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.DataSyncScope;
import io.yak.ops.api.enums.DataSyncType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.TaskInstanceService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.api.service.WorkflowInstanceService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSyncExecutionReportVO;
import io.yak.ops.api.vo.DataSyncExecutionStatsVO;
import io.yak.ops.api.vo.DataSyncInstanceActionResultVO;
import io.yak.ops.api.vo.DataSyncOverviewVO;
import io.yak.ops.api.vo.DataSyncTaskExecutionStateVO;
import io.yak.ops.api.vo.DataSyncTaskVO;
import io.yak.ops.common.enums.CommandType;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.entity.WorkflowTaskRelation;
import io.yak.ops.dao.model.DataSyncExecutionDailyRow;
import io.yak.ops.dao.model.DataSyncOverviewTaskRow;
import io.yak.ops.dao.model.DataSyncTaskPageRow;
import io.yak.ops.dao.model.DataSyncTaskWorkflowRow;
import io.yak.ops.dao.model.WorkflowInstanceSummaryDto;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.TaskDefinitionDao;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.dao.repository.WorkflowDefinitionDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.dao.repository.WorkflowTaskRelationDao;
import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;
import io.yak.ops.plugin.task.datasync.DataSyncRuntimeOptions;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;
import io.yak.ops.spi.enums.DbType;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataSyncInstanceServiceImplTest extends AbstractDataSyncServiceTest {

    @Test
    void executionStatsAggregateProjectScopedDailyStates() {
        DataSyncExecutionDailyRow success = dailyRow("2026-11-07", 0, 7, 3);
        DataSyncExecutionDailyRow failure = dailyRow("2026-11-07", 0, 6, 1);
        DataSyncExecutionDailyRow running = dailyRow("2026-11-07", 1, 1, 2);
        when(taskInstanceDao.queryDataSyncDailyExecution(eq(PROJECT_CODE), any(), any()))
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
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(TaskExecuteType.STREAM)))
                .thenReturn(new Page<>(1, 20));

        instanceService.listInstances(new User(), PROJECT_CODE, 1, 20, null, null, DataSyncType.REALTIME);

        verify(taskInstanceDao).queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(TaskExecuteType.STREAM));
    }

    @Test
    void archivedTaskInstancesRemainQueryableByTaskCode() {
        TaskDefinition task = taskDefinition(99L);
        task.setFlag(Flag.NO);
        Page<TaskInstance> page = new Page<>(1, 20);
        page.setTotal(2);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq(99L), isNull(), isNull())).thenReturn(page);

        assertEquals(2, instanceService.listInstances(new User(), PROJECT_CODE, 1, 20, 99L, null, null).getTotal());
    }

    @Test
    void instanceReturnsOriginalExecutionStateAndSchedulerTrigger() {
        TaskInstance instance = taskInstance(42);
        instance.setState(TaskExecutionStatus.FORCED_SUCCESS);
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(34);
        workflow.setCommandType(CommandType.SCHEDULER);
        when(taskInstanceDao.queryById(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);

        assertEquals(TaskExecutionStatus.FORCED_SUCCESS,
                instanceService.getInstance(new User(), PROJECT_CODE, 42).getStatus());
        assertEquals("SCHEDULER", instanceService.getInstance(new User(), PROJECT_CODE, 42).getTriggerType());
    }

    @Test
    void instanceStatusFilterUsesTaskExecutionStatusCode() {
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE),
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
    void stopRealtimeInstancePersistsTheSavepointBeforeReturning() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.RUNNING_EXECUTION);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
    void rerunStartsFromScratchAndSupersedesOldSavepoint() {
        User user = testUser();
        TaskInstance instance = streamTaskInstance(42, TaskExecutionStatus.KILL);
        WorkflowInstance workflow = actionWorkflow(34, WorkflowExecutionStatus.STOP);
        DataSyncRecoveryPoint point = availableRecoveryPoint(55L);
        WorkflowDefinition definition = workflowVersion(5);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any(int[].class)))
                .thenReturn(Collections.emptyList());
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(point);
        when(workflowDefinitionService.queryWorkflowDefinitionThrowExceptionIfNotFound(101L, 5))
                .thenReturn(definition);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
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
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(instance);
        when(workflowInstanceDao.queryById(34)).thenReturn(workflow);
        when(dataSyncRecoveryPointDao.queryByTaskInstanceId(42)).thenReturn(null);

        assertThrows(ServiceException.class,
                () -> instanceService.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE, true));

        verifyNoInteractions(executorService);
    }
}
