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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
class DataSyncServiceImplTest {

    private static final long PROJECT_CODE = 1001L;

    @Mock
    private ProjectService projectService;
    @Mock
    private DataSourceDao dataSourceDao;
    @Mock
    private TaskDefinitionDao taskDefinitionDao;
    @Mock
    private TaskInstanceDao taskInstanceDao;
    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;
    @Mock
    private WorkflowInstanceDao workflowInstanceDao;
    @Mock
    private WorkflowTaskRelationDao workflowTaskRelationDao;
    @Mock
    private WorkflowDefinitionService workflowDefinitionService;
    @Mock
    private WorkflowInstanceService workflowInstanceService;
    @Mock
    private DataSyncExecutionReportService dataSyncExecutionReportService;
    @Mock
    private DataSyncRecoveryPointDao dataSyncRecoveryPointDao;
    @Mock
    private TaskInstanceService taskInstanceService;
    @Mock
    private ExecutorService executorService;

    @InjectMocks
    private DataSyncServiceImpl service;

    @BeforeEach
    void stubTaskDefinitionActionLock() {
        lenient().when(taskDefinitionDao.queryByCodeForUpdate(anyLong()))
                .thenAnswer(invocation -> taskDefinition(invocation.getArgument(0)));
        lenient().when(workflowDefinitionDao.queryByCode(anyLong()))
                .thenAnswer(invocation -> Optional.of(onlineWorkflow(invocation.getArgument(0))));
    }

    @Test
    void executionStatsAggregateProjectScopedDailyStates() {
        DataSyncExecutionDailyRow success = dailyRow("2026-11-07", 0, 7, 3);
        DataSyncExecutionDailyRow failure = dailyRow("2026-11-07", 0, 6, 1);
        DataSyncExecutionDailyRow running = dailyRow("2026-11-07", 1, 1, 2);
        when(taskInstanceDao.queryDataSyncDailyExecution(eq(PROJECT_CODE), any(), any()))
                .thenReturn(Arrays.asList(success, failure, running));

        DataSyncExecutionStatsVO result = service.getExecutionStats(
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
                () -> service.getExecutionStats(user, PROJECT_CODE, end, end.minusDays(1)));
        assertThrows(ServiceException.class,
                () -> service.getExecutionStats(user, PROJECT_CODE, end.minusDays(90), end));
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
                service.getInstanceReport(new User(), PROJECT_CODE, 42);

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
                service.latestExecutionStates(user, PROJECT_CODE, Arrays.asList(99L, 100L));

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

    private static DataSyncExecutionDailyRow dailyRow(String day, int executeType, int state, long count) {
        DataSyncExecutionDailyRow row = new DataSyncExecutionDailyRow();
        row.setBucketDate(day);
        row.setExecuteType(executeType);
        row.setState(state);
        row.setInstanceCount(count);
        return row;
    }

    @Test
    void overviewCountsCurrentProjectTasksAndLatestWorkflowStates() {
        DataSyncOverviewTaskRow database = overviewTask(
                "{\"definition\":{\"source\":{\"tables\":\"sales.\\\\.*\"},\"pipeline\":{\"execution.runtime-mode\":\"BATCH\"}}}",
                ReleaseState.ONLINE, 1);
        DataSyncOverviewTaskRow multiTable = overviewTask(
                "{\"definition\":{\"source\":{\"tables\":\"sales.orders,sales.users\"},\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}",
                ReleaseState.ONLINE, 14);
        DataSyncOverviewTaskRow singleTable = overviewTask(
                "{\"definition\":{\"source\":{\"tables\":\"sales.orders\"},\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}",
                ReleaseState.OFFLINE, 6);
        when(taskDefinitionDao.queryDataSyncOverview(PROJECT_CODE))
                .thenReturn(Arrays.asList(database, multiTable, singleTable));
        when(dataSourceDao.countByProjectCode(PROJECT_CODE)).thenReturn(7L);
        Page<TaskInstance> failurePage = new Page<>(1, 5);
        failurePage.setRecords(Collections.singletonList(
                TaskInstance.builder().id(42).taskCode(99L).name("orders").build()));
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), any(int[].class), isNull())).thenReturn(failurePage);

        DataSyncOverviewVO overview = service.getOverview(new User(), PROJECT_CODE);

        assertEquals(7L, overview.getDataSourceCount());
        assertEquals(3, overview.getTaskCount());
        assertEquals(2, overview.getOnlineCount());
        assertEquals(1, overview.getOfflineCount());
        assertEquals(1, overview.getRunningCount());
        assertEquals(1, overview.getQueuedCount());
        assertEquals(1, overview.getFailedCount());
        assertEquals(0, overview.getUnreadableCount());
        assertEquals(1, overview.getTaskTypes().get(0).getOffline());
        assertEquals(1, overview.getTaskTypes().get(1).getRealtime());
        assertEquals(1, overview.getTaskTypes().get(2).getRealtime());
        assertEquals("42", overview.getRecentFailures().get(0).getInstanceId());
        verify(projectService).checkProjectAndAuthThrowException(any(), eq(PROJECT_CODE), isNull());
    }

    private static DataSyncOverviewTaskRow overviewTask(String params, ReleaseState release, int state) {
        DataSyncOverviewTaskRow row = new DataSyncOverviewTaskRow();
        row.setTaskParams(params);
        row.setReleaseState(release.getCode());
        row.setLatestWorkflowState(state);
        return row;
    }

    @Test
    void rejectsDatasourceFromAnotherProjectBeforeCreatingTask() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"type\":\"mysql\",\"datasource-id\":\"1\",\"tables\":\"src_db.orders\",\"scan.startup.mode\":\"initial\"},\"sink\":{\"type\":\"jdbc\",\"datasource-id\":\"2\",\"exclude.schema.changes\":[\"drop.column\"]},\"route\":[{\"source-table\":\"src_db.orders\",\"sink-table\":\"dst_db.orders\"}],\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}"));
        DataSource source = new DataSource();
        source.setType(DbType.MYSQL);
        when(dataSourceDao.queryByIdAndProjectCode(1, PROJECT_CODE)).thenReturn(source);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), error.getCode());
        verify(dataSourceDao).queryByIdAndProjectCode(1, PROJECT_CODE);
        verify(dataSourceDao).queryByIdAndProjectCode(2, PROJECT_CODE);
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void rejectsUnsupportedDatasourceTypeBeforeCreatingTask() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"type\":\"mysql\",\"datasource-id\":\"1\",\"tables\":\"src_db.orders\",\"scan.startup.mode\":\"initial\"},\"sink\":{\"type\":\"jdbc\",\"datasource-id\":\"2\",\"exclude.schema.changes\":[\"drop.column\"]},\"route\":[{\"source-table\":\"src_db.orders\",\"sink-table\":\"dst_db.orders\"}],\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}"));
        DataSource source = new DataSource();
        source.setType(DbType.MYSQL);
        DataSource sink = new DataSource();
        sink.setType(DbType.POSTGRESQL);
        when(dataSourceDao.queryByIdAndProjectCode(1, PROJECT_CODE)).thenReturn(source);
        when(dataSourceDao.queryByIdAndProjectCode(2, PROJECT_CODE)).thenReturn(sink);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void rejectsCredentialsEmbeddedInTaskDefinition() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"auth\":{\"token\":\"must-not-be-saved\"}}}}"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        assertTrue(error.getMessage().contains(
                "Pipeline must reference Yak Ops datasources, not inline credentials"));
        verifyNoInteractions(dataSourceDao, workflowDefinitionService);
    }

    @Test
    void rejectsTaskDefinitionWithoutPipelineDefinition() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject("{}"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(dataSourceDao, workflowDefinitionService);
    }

    @Test
    void taskStatusFilterUsesNativeReleaseState() {
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(ReleaseState.ONLINE.getCode()), isNull(), isNull())).thenReturn(new Page<>(1, 20));

        assertEquals(0, service.listTasks(new User(), PROJECT_CODE, 1, 20, null, ReleaseState.ONLINE, null, null)
                .getTotal());
    }

    @Test
    void taskSyncTypeFilterMapsOfflineToBatchBeforePagination() {
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), eq(TaskExecuteType.BATCH)))
                .thenReturn(new Page<>(1, 20));

        service.listTasks(new User(), PROJECT_CODE, 1, 20, null, null, null, DataSyncType.OFFLINE);

        verify(taskDefinitionDao).queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), eq(TaskExecuteType.BATCH));
    }

    @Test
    void instanceSyncTypeFilterMapsRealtimeToStreamBeforePagination() {
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(TaskExecuteType.STREAM)))
                .thenReturn(new Page<>(1, 20));

        service.listInstances(new User(), PROJECT_CODE, 1, 20, null, null, DataSyncType.REALTIME);

        verify(taskInstanceDao).queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(TaskExecuteType.STREAM));
    }

    @Test
    void scopeFilterAppliesBeforeDatabasePagination() {
        DataSyncOverviewTaskRow database = overviewTask(
                "{\"definition\":{\"source\":{\"tables\":\"sales.\\\\.*\"},\"pipeline\":{\"execution.runtime-mode\":\"BATCH\"}}}",
                ReleaseState.ONLINE, 1);
        database.setTaskCode(11L);
        DataSyncOverviewTaskRow multiTable = overviewTask(
                "{\"definition\":{\"source\":{\"tables\":\"sales.orders,sales.users\"},\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}",
                ReleaseState.ONLINE, 14);
        multiTable.setTaskCode(22L);
        DataSyncOverviewTaskRow singleTable = overviewTask(
                "{\"definition\":{\"source\":{\"tables\":\"sales.orders\"},\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}",
                ReleaseState.OFFLINE, 6);
        singleTable.setTaskCode(33L);
        when(taskDefinitionDao.queryDataSyncOverview(PROJECT_CODE))
                .thenReturn(Arrays.asList(database, multiTable, singleTable));
        Page<DataSyncTaskPageRow> page = new Page<>(2, 20);
        page.setTotal(1);
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq("sales"), isNull(), eq(ReleaseState.ONLINE.getCode()), eq(Collections.singletonList(22L)), isNull()))
                .thenReturn(page);

        PageInfo<DataSyncTaskVO> result = service.listTasks(new User(), PROJECT_CODE, 2, 20,
                "sales", ReleaseState.ONLINE, DataSyncScope.MULTI_TABLE, null);

        assertEquals(1, result.getTotal());
        assertEquals(2, result.getCurrentPage());
        verify(projectService).checkProjectAndAuthThrowException(any(), eq(PROJECT_CODE), isNull());
    }

    @Test
    void scopeFilterReturnsEmptyPageWhenNoTaskMatches() {
        when(taskDefinitionDao.queryDataSyncOverview(PROJECT_CODE))
                .thenReturn(Collections.singletonList(overviewTask(
                        "{\"definition\":{\"source\":{\"tables\":\"sales.orders\"},\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}",
                        ReleaseState.ONLINE, 1)));

        PageInfo<DataSyncTaskVO> result = service.listTasks(new User(), PROJECT_CODE, 1, 20,
                null, null, DataSyncScope.DATABASE, null);

        assertEquals(0, result.getTotal());
        assertTrue(result.getTotalList().isEmpty());
        verify(taskDefinitionDao, never()).queryDataSyncPage(any(), eq(PROJECT_CODE), any(), any(), any(), any(), any(), isNull());
    }

    @Test
    void archiveHidesTaskAndDeletesHistoricalInstances() {
        TaskDefinition task = taskDefinition(99L);
        task.setTaskParams("{}");
        WorkflowDefinition workflow = workflow(101L, 99L);
        WorkflowTaskRelation relation = relation(101L, 99L);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any()))
                .thenReturn(Collections.emptyList());
        when(taskDefinitionDao.updateById(task)).thenReturn(true);
        when(workflowDefinitionDao.updateById(workflow)).thenReturn(true);

        service.deleteTask(new User(), PROJECT_CODE, 99L);

        assertEquals(Flag.NO, task.getFlag());
        assertEquals(Flag.NO, workflow.getFlag());
        assertTrue(service.getTask(new User(), PROJECT_CODE, 99L).isArchived());
        assertThrows(ServiceException.class, () -> service.publish(new User(), PROJECT_CODE, 99L,
                publication(1)));
        verify(workflowInstanceService).deleteWorkflowInstanceByWorkflowDefinitionCode(101L);
        verifyNoInteractions(workflowDefinitionService, taskInstanceDao);
    }

    @Test
    void batchDeleteArchivesEveryTaskAfterAllTasksPassValidation() {
        TaskDefinition firstTask = taskDefinition(99L);
        TaskDefinition secondTask = taskDefinition(100L);
        WorkflowDefinition firstWorkflow = workflow(101L, 99L);
        WorkflowDefinition secondWorkflow = workflow(102L, 100L);
        WorkflowTaskRelation firstRelation = relation(101L, 99L);
        WorkflowTaskRelation secondRelation = relation(102L, 100L);

        when(taskDefinitionDao.queryByCode(99L)).thenReturn(firstTask);
        when(taskDefinitionDao.queryByCode(100L)).thenReturn(secondTask);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(firstRelation));
        when(workflowTaskRelationDao.queryByTaskCode(100L)).thenReturn(Collections.singletonList(secondRelation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(firstRelation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(102L))
                .thenReturn(Collections.singletonList(secondRelation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(firstWorkflow));
        when(workflowDefinitionDao.queryByCode(102L)).thenReturn(Optional.of(secondWorkflow));
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any()))
                .thenReturn(Collections.emptyList());
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(102L), any()))
                .thenReturn(Collections.emptyList());
        when(taskDefinitionDao.updateById(firstTask)).thenReturn(true);
        when(taskDefinitionDao.updateById(secondTask)).thenReturn(true);
        when(workflowDefinitionDao.updateById(firstWorkflow)).thenReturn(true);
        when(workflowDefinitionDao.updateById(secondWorkflow)).thenReturn(true);

        service.deleteTasks(new User(), PROJECT_CODE, "99,100");

        assertEquals(Flag.NO, firstTask.getFlag());
        assertEquals(Flag.NO, secondTask.getFlag());
        assertEquals(Flag.NO, firstWorkflow.getFlag());
        assertEquals(Flag.NO, secondWorkflow.getFlag());
        verify(taskDefinitionDao).updateById(firstTask);
        verify(taskDefinitionDao).updateById(secondTask);
        verify(workflowDefinitionDao).updateById(firstWorkflow);
        verify(workflowDefinitionDao).updateById(secondWorkflow);
        verify(workflowInstanceService).deleteWorkflowInstanceByWorkflowDefinitionCode(101L);
        verify(workflowInstanceService).deleteWorkflowInstanceByWorkflowDefinitionCode(102L);
        verifyNoInteractions(workflowDefinitionService, taskInstanceDao);
    }

    @Test
    void batchDeleteValidatesEveryTaskBeforeArchivingAnyTask() {
        TaskDefinition firstTask = taskDefinition(99L);
        WorkflowDefinition firstWorkflow = workflow(101L, 99L);
        WorkflowDefinition secondWorkflow = workflow(102L, 100L);
        WorkflowTaskRelation firstRelation = relation(101L, 99L);
        WorkflowTaskRelation secondRelation = relation(102L, 100L);

        when(taskDefinitionDao.queryByCode(99L)).thenReturn(firstTask);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(firstRelation));
        when(workflowTaskRelationDao.queryByTaskCode(100L)).thenReturn(Collections.singletonList(secondRelation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(firstRelation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(102L))
                .thenReturn(Collections.singletonList(secondRelation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(firstWorkflow));
        when(workflowDefinitionDao.queryByCode(102L)).thenReturn(Optional.of(secondWorkflow));
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any()))
                .thenReturn(Collections.emptyList());
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(102L), any()))
                .thenReturn(Collections.singletonList(null));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.deleteTasks(new User(), PROJECT_CODE, "99,100"));

        assertEquals(Status.WORKFLOW_INSTANCE_EXIST.getCode(), error.getCode());
        verify(taskDefinitionDao, never()).updateById(any(TaskDefinition.class));
        verify(workflowDefinitionDao, never()).updateById(any(WorkflowDefinition.class));
        verifyNoInteractions(workflowInstanceService);
    }

    @Test
    void batchDeleteRejectsMalformedTaskCodeListBeforeQueryingTasks() {
        assertThrows(ServiceException.class,
                () -> service.deleteTasks(new User(), PROJECT_CODE, "99,,100"));

        verifyNoInteractions(taskDefinitionDao, workflowDefinitionDao, workflowInstanceDao, workflowTaskRelationDao);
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

        assertEquals(2, service.listInstances(new User(), PROJECT_CODE, 1, 20, 99L, null, null).getTotal());
    }

    @Test
    void updateRejectsOutdatedRevision() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        WorkflowDefinition workflow = workflow(101L, 99L);
        WorkflowTaskRelation relation = relation(101L, 99L);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setExpectedRevision(3);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService, dataSourceDao);
    }

    @Test
    void updateRejectsRunningWorkflowEvenWhenDefinitionIsOffline() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        WorkflowDefinition workflow = workflow(101L, 99L);
        WorkflowTaskRelation relation = relation(101L, 99L);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any(int[].class)))
                .thenReturn(Collections.singletonList(new WorkflowInstanceSummaryDto()));

        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("changed_sync");
        request.setRemark("updated");
        request.setExpectedRevision(4);
        request.setParameters(validParameters());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.WORKFLOW_INSTANCE_EXIST.getCode(), error.getCode());
        verify(taskDefinitionDao, never()).compareAndSetDataSyncRevision(eq(PROJECT_CODE), eq(99L), eq(4));
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void updateRejectsRacingRevisionChanges() {
        prepareDataSyncTask(ReleaseState.OFFLINE);
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("changed_sync");
        request.setRemark("updated");
        request.setExpectedRevision(4);
        request.setParameters(validParameters());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verify(taskDefinitionDao).compareAndSetDataSyncRevision(PROJECT_CODE, 99L, 4);
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void updateSkipsUnchangedDefinitionsWithoutConsumingRevision() {
        prepareDataSyncTask(ReleaseState.OFFLINE);
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setRemark("original");
        request.setExpectedRevision(4);
        request.setParameters(validParameters());

        service.updateTask(testUser(), PROJECT_CODE, 99L, request);

        verify(taskDefinitionDao, never()).compareAndSetDataSyncRevision(eq(PROJECT_CODE), eq(99L), eq(4));
        verifyNoInteractions(workflowDefinitionService);
    }

    private static DataSyncPublishRequest publication(int version) {
        DataSyncPublishRequest request = new DataSyncPublishRequest();
        request.setVersion(version);
        request.setExpectedRevision(version);
        return request;
    }

    @Test
    void publishRejectsStaleTaskVersion() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.publish(testUser(), PROJECT_CODE, 99L, publication(3)));
        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void publishRejectsOutdatedExpectedRevision() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        DataSyncPublishRequest request = publication(4);
        request.setExpectedRevision(3);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.publish(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void publishCurrentVersionThroughWorkflowService() {
        prepareDataSyncTask(ReleaseState.OFFLINE);
        service.publish(testUser(), PROJECT_CODE, 99L, publication(4));
        verify(workflowDefinitionService).onlineWorkflowDefinition(any(), eq(PROJECT_CODE), eq(101L));
    }

    private static User testUser() {
        User user = new User();
        user.setId(1);
        return user;
    }

    private void prepareDataSyncTask(ReleaseState releaseState) {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        task.setName("order_sync");
        task.setDescription("original");
        task.setWorkerGroup("default");
        task.setTaskParams(JSONUtils.toJsonString(validParameters()));
        WorkflowDefinition workflow = workflow(101L, 99L);
        workflow.setReleaseState(releaseState);
        WorkflowTaskRelation relation = relation(101L, 99L);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));

        DataSource mysql = new DataSource();
        mysql.setType(DbType.MYSQL);
        when(dataSourceDao.queryByIdAndProjectCode(1, PROJECT_CODE)).thenReturn(mysql);
        when(dataSourceDao.queryByIdAndProjectCode(2, PROJECT_CODE)).thenReturn(mysql);
    }

    private static com.fasterxml.jackson.databind.JsonNode validParameters() {
        return JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"type\":\"mysql\",\"datasource-id\":\"1\",\"tables\":\"src_db.orders\",\"scan.startup.mode\":\"initial\"},\"sink\":{\"type\":\"jdbc\",\"datasource-id\":\"2\",\"exclude.schema.changes\":[\"drop.column\"]},\"route\":[{\"source-table\":\"src_db.orders\",\"sink-table\":\"dst_db.orders\"}],\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}");
    }

    @Test
    void taskReturnsNativeReleaseState() {
        TaskDefinition task = taskDefinition(99L);
        WorkflowDefinition workflow = workflow(101L, 99L);
        workflow.setReleaseState(ReleaseState.ONLINE);
        WorkflowTaskRelation relation = relation(101L, 99L);
        task.setTaskParams("{}");
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));

        assertEquals(ReleaseState.ONLINE, service.getTask(new User(), PROJECT_CODE, 99L).getStatus());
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
                service.getInstance(new User(), PROJECT_CODE, 42).getStatus());
        assertEquals("SCHEDULER", service.getInstance(new User(), PROJECT_CODE, 42).getTriggerType());
    }

    @Test
    void instanceStatusFilterUsesTaskExecutionStatusCode() {
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE),
                eq("DATA_SYNC"), isNull(), argThat(states -> states != null && states.length == 1
                        && states[0] == TaskExecutionStatus.DISPATCH.getCode()), isNull()))
                .thenReturn(new Page<>(1, 20));
        assertEquals(0, service.listInstances(new User(), PROJECT_CODE, 1, 20,
                null, TaskExecutionStatus.DISPATCH, null).getTotal());
    }

    private static TaskDefinition taskDefinition(long taskCode) {
        TaskDefinition task = new TaskDefinition();
        task.setCode(taskCode);
        task.setProjectCode(PROJECT_CODE);
        task.setTaskType("DATA_SYNC");
        task.setFlag(Flag.YES);
        return task;
    }

    private static WorkflowDefinition workflow(long code, long taskCode) {
        WorkflowDefinition workflow = new WorkflowDefinition();
        workflow.setCode(code);
        workflow.setProjectCode(PROJECT_CODE);
        workflow.setName("data_sync_" + taskCode);
        workflow.setReleaseState(ReleaseState.OFFLINE);
        workflow.setFlag(Flag.YES);
        return workflow;
    }

    private static WorkflowDefinition onlineWorkflow(long code) {
        WorkflowDefinition workflow = workflow(code, 99L);
        workflow.setReleaseState(ReleaseState.ONLINE);
        return workflow;
    }

    private static WorkflowTaskRelation relation(long workflowCode, long taskCode) {
        WorkflowTaskRelation relation = new WorkflowTaskRelation();
        relation.setWorkflowDefinitionCode(workflowCode);
        relation.setProjectCode(PROJECT_CODE);
        relation.setPreTaskCode(0);
        relation.setPostTaskCode(taskCode);
        return relation;
    }

    private static TaskInstance taskInstance(int id) {
        TaskInstance instance = new TaskInstance();
        instance.setId(id);
        instance.setProjectCode(PROJECT_CODE);
        instance.setTaskCode(99L);
        instance.setTaskType("DATA_SYNC");
        instance.setWorkflowInstanceId(34);
        return instance;
    }

    @Test
    void taskListNeedsReadPermissionOnly() {
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(new Page<>(1, 20));
        User user = new User();

        assertEquals(0, service.listTasks(user, PROJECT_CODE, 1, 20, null, null, null, null)
                .getTotal());

        verify(projectService).checkProjectAndAuthThrowException(user, PROJECT_CODE, null);
        verify(projectService, never()).checkHasProjectWritePermissionThrowException(user, PROJECT_CODE);
    }

    @Test
    void taskPagePreservesBackendPaginationFields() {
        Page<DataSyncTaskPageRow> page = new Page<>(2, 20);
        page.setTotal(45);
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(page);

        PageInfo<DataSyncTaskVO> result = service.listTasks(new User(), PROJECT_CODE, 2, 20, null, null, null, null);

        assertEquals(45, result.getTotal());
        assertEquals(2, result.getCurrentPage());
        assertEquals(20, result.getPageNo());
        assertEquals(3, result.getTotalPage());
        assertTrue(result.getTotalList().isEmpty());
        verifyNoInteractions(workflowTaskRelationDao);
    }

    @Test
    void taskPageUsesWorkflowMetadataFromSingleQuery() {
        DataSyncTaskPageRow row = new DataSyncTaskPageRow();
        row.setCode(99L);
        row.setName("orders");
        row.setVersion(4);
        row.setFlag(Flag.YES);
        row.setTaskParams(JSONUtils.toJsonString(validParameters()));
        row.setWorkflowCode(101L);
        row.setWorkflowReleaseState(ReleaseState.ONLINE.getCode());
        Page<DataSyncTaskPageRow> page = new Page<>(1, 20);
        page.setRecords(Collections.singletonList(row));
        page.setTotal(1);
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(page);

        DataSyncTaskVO task = service.listTasks(new User(), PROJECT_CODE, 1, 20, null, null, null, null)
                .getTotalList().get(0);

        assertEquals("101", task.getWorkflowCode());
        assertEquals(ReleaseState.ONLINE, task.getStatus());
        verifyNoInteractions(workflowDefinitionDao, workflowTaskRelationDao);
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

        assertEquals("42", service.getInstance(new User(), PROJECT_CODE, 42).getId());
        assertEquals("order_sync", service.getInstance(new User(), PROJECT_CODE, 42).getTaskName());

        verifyNoInteractions(workflowTaskRelationDao, workflowDefinitionDao);
    }

    @Test
    void latestActiveInstancesExcludeFaultToleranceState() {
        when(taskDefinitionDao.queryByCodes(any()))
                .thenReturn(Collections.singletonList(taskDefinition(99L)));
        when(taskInstanceDao.queryLatestByTaskCodes(eq(PROJECT_CODE), eq("DATA_SYNC"), any(), any()))
                .thenReturn(Collections.emptyList());

        service.latestInstances(testUser(), PROJECT_CODE, Collections.singletonList(99L), true);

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP);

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, false);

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
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, false));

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

        service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP);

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
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP));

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP);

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
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RESUME));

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
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE));
        assertThrows(ServiceException.class,
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RERUN));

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.STOP, false);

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RESUME);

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RERUN);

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
                service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE);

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
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE));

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
                () -> service.performInstanceAction(user, PROJECT_CODE, 42, DataSyncInstanceAction.RECOVER_FAILURE));

        verifyNoInteractions(executorService);
    }

    private static TaskInstance streamTaskInstance(int id, TaskExecutionStatus state) {
        TaskInstance instance = taskInstance(id);
        instance.setTaskExecuteType(TaskExecuteType.STREAM);
        instance.setTaskDefinitionVersion(4);
        instance.setState(state);
        instance.setHost("worker-1");
        return instance;
    }

    private static WorkflowInstance actionWorkflow(int id, WorkflowExecutionStatus state) {
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(id);
        workflow.setProjectCode(PROJECT_CODE);
        workflow.setWorkflowDefinitionCode(101L);
        workflow.setWorkflowDefinitionVersion(5);
        workflow.setState(state);
        workflow.setWorkerGroup("default");
        workflow.setTenantCode("default");
        workflow.setDryRun(0);
        return workflow;
    }

    private static WorkflowDefinition workflowVersion(int version) {
        WorkflowDefinition definition = workflow(101L, 99L);
        definition.setVersion(version);
        definition.setReleaseState(ReleaseState.OFFLINE);
        return definition;
    }

    private static DataSyncRecoveryPoint availableCheckpoint(long id) {
        DataSyncRecoveryPoint point = new DataSyncRecoveryPoint();
        point.setId(id);
        point.setTaskInstanceId(42);
        point.setProjectCode(PROJECT_CODE);
        point.setTaskCode(99L);
        point.setTaskDefinitionVersion(4);
        point.setRuntimeMode("LOCAL_MINICLUSTER");
        point.setExecutionId("execution-1");
        point.setJobId("job-1");
        point.setRecoveryPointId("execution-1:checkpoint:12");
        point.setCheckpointId("12");
        point.setRecoveryType("CHECKPOINT");
        point.setRestorePath("file:///yak-ops/checkpoints/chk-12");
        point.setCompletedAt(new java.util.Date());
        point.setState("AVAILABLE");
        return point;
    }

    private static DataSyncRecoveryPoint availableRecoveryPoint(long id) {
        DataSyncRecoveryPoint point = new DataSyncRecoveryPoint();
        point.setId(id);
        point.setTaskInstanceId(42);
        point.setProjectCode(PROJECT_CODE);
        point.setTaskCode(99L);
        point.setTaskDefinitionVersion(4);
        point.setRuntimeMode("LOCAL_MINICLUSTER");
        point.setRecoveryPointId("execution-1:savepoint:55");
        point.setRecoveryType("SAVEPOINT");
        point.setRestorePath("file:///yak-ops/savepoints/savepoint-42");
        point.setCompletedAt(new java.util.Date());
        point.setState("AVAILABLE");
        return point;
    }


}
