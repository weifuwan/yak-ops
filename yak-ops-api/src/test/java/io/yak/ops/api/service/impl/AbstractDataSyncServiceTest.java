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
import io.yak.ops.api.service.datasync.lifecycle.DataSyncLifecycleStrategyResolver;
import io.yak.ops.api.service.datasync.lifecycle.OfflineDataSyncLifecycleStrategy;
import io.yak.ops.api.service.datasync.lifecycle.RealtimeDataSyncLifecycleStrategy;

abstract class AbstractDataSyncServiceTest {

    protected static final long PROJECT_CODE = 1001L;

    @Mock
    protected ProjectService projectService;
    @Mock
    protected DataSourceDao dataSourceDao;
    @Mock
    protected TaskDefinitionDao taskDefinitionDao;
    @Mock
    protected TaskInstanceDao taskInstanceDao;
    @Mock
    protected WorkflowDefinitionDao workflowDefinitionDao;
    @Mock
    protected WorkflowInstanceDao workflowInstanceDao;
    @Mock
    protected WorkflowTaskRelationDao workflowTaskRelationDao;
    @Mock
    protected WorkflowDefinitionService workflowDefinitionService;
    @Mock
    protected WorkflowInstanceService workflowInstanceService;
    @Mock
    protected DataSyncExecutionReportService dataSyncExecutionReportService;
    @Mock
    protected DataSyncRecoveryPointDao dataSyncRecoveryPointDao;
    @Mock
    protected TaskInstanceService taskInstanceService;
    @Mock
    protected ExecutorService executorService;

    protected DataSyncDefinitionServiceImpl definitionService;
    protected DataSyncInstanceServiceImpl instanceService;

    @BeforeEach
    void setUpServices() {
        DataSyncLifecycleStrategyResolver resolver = new DataSyncLifecycleStrategyResolver(
                new OfflineDataSyncLifecycleStrategy(executorService),
                new RealtimeDataSyncLifecycleStrategy(taskInstanceService, dataSyncRecoveryPointDao,
                        dataSyncExecutionReportService, workflowDefinitionService, workflowInstanceDao, executorService));
        definitionService = new DataSyncDefinitionServiceImpl(projectService, dataSourceDao, taskDefinitionDao,
                taskInstanceDao, workflowDefinitionDao, workflowInstanceDao, workflowTaskRelationDao,
                workflowDefinitionService, workflowInstanceService);
        instanceService = new DataSyncInstanceServiceImpl(projectService, taskDefinitionDao, taskInstanceDao,
                workflowDefinitionDao, workflowInstanceDao, dataSyncExecutionReportService,
                dataSyncRecoveryPointDao, resolver);
        lenient().when(taskDefinitionDao.queryByCodeForUpdate(anyLong()))
                .thenAnswer(invocation -> taskDefinition(invocation.getArgument(0)));
        lenient().when(workflowDefinitionDao.queryByCode(anyLong()))
                .thenAnswer(invocation -> Optional.of(onlineWorkflow(invocation.getArgument(0))));
    }

    protected static DataSyncExecutionDailyRow dailyRow(String day, int executeType, int state, long count) {
        DataSyncExecutionDailyRow row = new DataSyncExecutionDailyRow();
        row.setBucketDate(day);
        row.setExecuteType(executeType);
        row.setState(state);
        row.setInstanceCount(count);
        return row;
    }

    protected static DataSyncOverviewTaskRow overviewTask(String params, ReleaseState release, int state) {
        DataSyncOverviewTaskRow row = new DataSyncOverviewTaskRow();
        row.setTaskParams(params);
        row.setReleaseState(release.getCode());
        row.setLatestWorkflowState(state);
        return row;
    }

    protected static DataSyncPublishRequest publication(int version) {
        DataSyncPublishRequest request = new DataSyncPublishRequest();
        request.setVersion(version);
        request.setExpectedRevision(version);
        return request;
    }

    protected static User testUser() {
        User user = new User();
        user.setId(1);
        return user;
    }

    protected void prepareDataSyncTask(ReleaseState releaseState) {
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

    protected static com.fasterxml.jackson.databind.JsonNode validParameters() {
        return JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"type\":\"mysql\",\"datasource-id\":\"1\",\"tables\":\"src_db.orders\",\"scan.startup.mode\":\"initial\"},\"sink\":{\"type\":\"jdbc\",\"datasource-id\":\"2\",\"exclude.schema.changes\":[\"drop.column\"]},\"route\":[{\"source-table\":\"src_db.orders\",\"sink-table\":\"dst_db.orders\"}],\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}");
    }

    protected static TaskDefinition taskDefinition(long taskCode) {
        TaskDefinition task = new TaskDefinition();
        task.setCode(taskCode);
        task.setProjectCode(PROJECT_CODE);
        task.setTaskType("DATA_SYNC");
        task.setFlag(Flag.YES);
        return task;
    }

    protected static WorkflowDefinition workflow(long code, long taskCode) {
        WorkflowDefinition workflow = new WorkflowDefinition();
        workflow.setCode(code);
        workflow.setProjectCode(PROJECT_CODE);
        workflow.setName("data_sync_" + taskCode);
        workflow.setReleaseState(ReleaseState.OFFLINE);
        workflow.setFlag(Flag.YES);
        return workflow;
    }

    protected static WorkflowDefinition onlineWorkflow(long code) {
        WorkflowDefinition workflow = workflow(code, 99L);
        workflow.setReleaseState(ReleaseState.ONLINE);
        return workflow;
    }

    protected static WorkflowTaskRelation relation(long workflowCode, long taskCode) {
        WorkflowTaskRelation relation = new WorkflowTaskRelation();
        relation.setWorkflowDefinitionCode(workflowCode);
        relation.setProjectCode(PROJECT_CODE);
        relation.setPreTaskCode(0);
        relation.setPostTaskCode(taskCode);
        return relation;
    }

    protected static TaskInstance taskInstance(int id) {
        TaskInstance instance = new TaskInstance();
        instance.setId(id);
        instance.setProjectCode(PROJECT_CODE);
        instance.setTaskCode(99L);
        instance.setTaskType("DATA_SYNC");
        instance.setWorkflowInstanceId(34);
        return instance;
    }

    protected static TaskInstance streamTaskInstance(int id, TaskExecutionStatus state) {
        TaskInstance instance = taskInstance(id);
        instance.setTaskExecuteType(TaskExecuteType.STREAM);
        instance.setTaskDefinitionVersion(4);
        instance.setState(state);
        instance.setHost("worker-1");
        return instance;
    }

    protected static WorkflowInstance actionWorkflow(int id, WorkflowExecutionStatus state) {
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

    protected static WorkflowDefinition workflowVersion(int version) {
        WorkflowDefinition definition = workflow(101L, 99L);
        definition.setVersion(version);
        definition.setReleaseState(ReleaseState.OFFLINE);
        return definition;
    }

    protected static DataSyncRecoveryPoint availableCheckpoint(long id) {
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

    protected static DataSyncRecoveryPoint availableRecoveryPoint(long id) {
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
