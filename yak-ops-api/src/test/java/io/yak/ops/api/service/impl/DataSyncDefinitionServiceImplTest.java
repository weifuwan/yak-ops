package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.yak.ops.api.dto.datasync.DataSyncPublishRequest;
import io.yak.ops.api.dto.datasync.DataSyncTaskRequest;
import io.yak.ops.api.enums.DataSyncType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSyncOverviewVO;
import io.yak.ops.api.vo.DataSyncTaskVO;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowTaskRelation;
import io.yak.ops.dao.model.DataSyncOverviewTaskRow;
import io.yak.ops.dao.model.DataSyncTaskPageRow;
import io.yak.ops.dao.model.WorkflowInstanceSummaryDto;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.spi.enums.DbType;

import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@ExtendWith(MockitoExtension.class)
class DataSyncDefinitionServiceImplTest extends AbstractDataSyncServiceTest {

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

        DataSyncOverviewVO overview = definitionService.getOverview(new User(), PROJECT_CODE);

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

    @Test
    void rejectsDatasourceFromAnotherProjectBeforeCreatingTask() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"type\":\"mysql\",\"datasource-id\":\"1\",\"tables\":\"src_db.orders\",\"scan.startup.mode\":\"initial\"},\"sink\":{\"type\":\"jdbc\",\"datasource-id\":\"2\",\"exclude.schema.changes\":[\"drop.column\"]},\"route\":[{\"source-table\":\"src_db.orders\",\"sink-table\":\"dst_db.orders\"}],\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}", SyncDefinition.class));
        DataSource source = new DataSource();
        source.setType(DbType.MYSQL);
        when(dataSourceDao.queryByIdAndProjectCode(1, PROJECT_CODE)).thenReturn(source);

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.createTask(new User(), PROJECT_CODE, request));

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
                "{\"definition\":{\"source\":{\"type\":\"mysql\",\"datasource-id\":\"1\",\"tables\":\"src_db.orders\",\"scan.startup.mode\":\"initial\"},\"sink\":{\"type\":\"jdbc\",\"datasource-id\":\"2\",\"exclude.schema.changes\":[\"drop.column\"]},\"route\":[{\"source-table\":\"src_db.orders\",\"sink-table\":\"dst_db.orders\"}],\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}", SyncDefinition.class));
        DataSource source = new DataSource();
        source.setType(DbType.MYSQL);
        DataSource sink = new DataSource();
        sink.setType(DbType.SQLSERVER);
        when(dataSourceDao.queryByIdAndProjectCode(1, PROJECT_CODE)).thenReturn(source);
        when(dataSourceDao.queryByIdAndProjectCode(2, PROJECT_CODE)).thenReturn(sink);

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void rejectsCredentialsEmbeddedInTaskDefinition() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject(
                "{\"definition\":{\"source\":{\"auth\":{\"token\":\"must-not-be-saved\"}}}}", SyncDefinition.class));

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        assertTrue(error.getMessage().contains(
                "Pipeline must reference Yak Ops datasources, not inline credentials"));
        verifyNoInteractions(dataSourceDao, workflowDefinitionService);
    }

    @Test
    void rejectsTaskDefinitionWithoutPipelineDefinition() {
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setParameters(JSONUtils.parseObject("{}", SyncDefinition.class));

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.createTask(new User(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(dataSourceDao, workflowDefinitionService);
    }

    @Test
    void taskStatusFilterUsesNativeReleaseState() {
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), eq(ReleaseState.ONLINE.getCode()), isNull(), isNull())).thenReturn(new Page<>(1, 20));

        assertEquals(0, definitionService.listTasks(new User(), PROJECT_CODE, 1, 20, null, ReleaseState.ONLINE, null, null)
                .getTotal());
    }

    @Test
    void taskSyncTypeFilterMapsOfflineToBatchBeforePagination() {
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), eq(TaskExecuteType.BATCH)))
                .thenReturn(new Page<>(1, 20));

        definitionService.listTasks(new User(), PROJECT_CODE, 1, 20, null, null, null, DataSyncType.OFFLINE);

        verify(taskDefinitionDao).queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), eq(TaskExecuteType.BATCH));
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
        when(taskDefinitionDao.queryDataSyncScopeCandidates(
                PROJECT_CODE, "DATA_SYNC", "sales", null, ReleaseState.ONLINE.getCode(), null))
                .thenReturn(Arrays.asList(database, multiTable, singleTable));
        Page<DataSyncTaskPageRow> page = new Page<>(2, 20);
        page.setTotal(1);
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                eq("sales"), isNull(), eq(ReleaseState.ONLINE.getCode()), eq(Collections.singletonList(22L)), isNull()))
                .thenReturn(page);

        PageInfo<DataSyncTaskVO> result = definitionService.listTasks(new User(), PROJECT_CODE, 2, 20,
                "sales", ReleaseState.ONLINE, Scope.MULTI_TABLE, null);

        assertEquals(1, result.getTotal());
        assertEquals(2, result.getCurrentPage());
        verify(projectService).checkProjectAndAuthThrowException(any(), eq(PROJECT_CODE), isNull());
    }

    @Test
    void scopeFilterReturnsEmptyPageWhenNoTaskMatches() {
        when(taskDefinitionDao.queryDataSyncScopeCandidates(PROJECT_CODE, "DATA_SYNC", null, null, null, null))
                .thenReturn(Collections.singletonList(overviewTask(
                        "{\"definition\":{\"source\":{\"tables\":\"sales.orders\"},\"pipeline\":{\"execution.runtime-mode\":\"STREAMING\"}}}",
                        ReleaseState.ONLINE, 1)));

        PageInfo<DataSyncTaskVO> result = definitionService.listTasks(new User(), PROJECT_CODE, 1, 20,
                null, null, Scope.DATABASE, null);

        assertEquals(0, result.getTotal());
        assertTrue(result.getTotalList().isEmpty());
        verify(taskDefinitionDao, never()).queryDataSyncPage(any(), eq(PROJECT_CODE), any(), any(), any(), any(), any(), isNull());
    }

    @Test
    void deleteTaskPhysicallyDeletesWorkflowAndItsExecutionHistory() {
        TaskDefinition task = taskDefinition(99L);
        task.setTaskParams("{}");
        WorkflowDefinition workflow = workflow(101L, 99L);
        WorkflowTaskRelation relation = relation(101L, 99L);
        User user = testUser();
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));
        when(workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(eq(101L), any()))
                .thenReturn(Collections.emptyList());

        definitionService.deleteTask(user, PROJECT_CODE, 99L);

        verify(workflowDefinitionService).deleteWorkflowDefinitionByCode(user, 101L);
        verify(taskDefinitionDao, never()).updateById(any(TaskDefinition.class));
        verify(workflowDefinitionDao, never()).updateById(any(WorkflowDefinition.class));
        verifyNoInteractions(workflowInstanceService, taskInstanceDao);
    }

    @Test
    void batchDeletePhysicallyDeletesEveryWorkflowAfterAllTasksPassValidation() {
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
        User user = testUser();
        definitionService.deleteTasks(user, PROJECT_CODE, "99,100");

        org.mockito.InOrder deletionOrder = org.mockito.Mockito.inOrder(workflowDefinitionService);
        deletionOrder.verify(workflowDefinitionService).deleteWorkflowDefinitionByCode(user, 101L);
        deletionOrder.verify(workflowDefinitionService).deleteWorkflowDefinitionByCode(user, 102L);
        verify(taskDefinitionDao, never()).updateById(any(TaskDefinition.class));
        verify(workflowDefinitionDao, never()).updateById(any(WorkflowDefinition.class));
        verifyNoInteractions(workflowInstanceService, taskInstanceDao);
    }

    @Test
    void batchDeleteValidatesEveryTaskBeforePhysicallyDeletingAnyTask() {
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
                () -> definitionService.deleteTasks(new User(), PROJECT_CODE, "99,100"));

        assertEquals(Status.WORKFLOW_INSTANCE_EXIST.getCode(), error.getCode());
        verify(taskDefinitionDao, never()).updateById(any(TaskDefinition.class));
        verify(workflowDefinitionDao, never()).updateById(any(WorkflowDefinition.class));
        verifyNoInteractions(workflowDefinitionService, workflowInstanceService);
    }

    @Test
    void legacyArchivedTaskCannotBeLoadedOrVersioned() {
        TaskDefinition task = taskDefinition(99L);
        task.setFlag(Flag.NO);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);

        assertThrows(ServiceException.class,
                () -> definitionService.getTask(new User(), PROJECT_CODE, 99L));
        assertThrows(ServiceException.class,
                () -> definitionService.getVersion(new User(), PROJECT_CODE, 99L, 1));

        verifyNoInteractions(workflowTaskRelationDao);
    }

    @Test
    void batchDeleteRejectsMalformedTaskCodeListBeforeQueryingTasks() {
        assertThrows(ServiceException.class,
                () -> definitionService.deleteTasks(new User(), PROJECT_CODE, "99,,100"));

        verifyNoInteractions(taskDefinitionDao, workflowDefinitionDao, workflowInstanceDao, workflowTaskRelationDao);
    }

    @Test
    void updateRejectsOutdatedRevision() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        WorkflowDefinition workflow = workflow(101L, 99L);
        WorkflowTaskRelation relation = relation(101L, 99L);
        when(taskDefinitionDao.queryByCodeForUpdate(99L)).thenReturn(task);
        when(workflowTaskRelationDao.queryByTaskCode(99L)).thenReturn(Collections.singletonList(relation));
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(101L))
                .thenReturn(Collections.singletonList(relation));
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflow));
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setExpectedRevision(3);

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService, dataSourceDao);
    }

    @Test
    void updateRejectsRunningWorkflowEvenWhenDefinitionIsOffline() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        WorkflowDefinition workflow = workflow(101L, 99L);
        WorkflowTaskRelation relation = relation(101L, 99L);
        when(taskDefinitionDao.queryByCodeForUpdate(99L)).thenReturn(task);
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
        request.setParameters(JSONUtils.parseObject(JSONUtils.toJsonString(validParameters()), SyncDefinition.class));

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.WORKFLOW_INSTANCE_EXIST.getCode(), error.getCode());
        verify(taskDefinitionDao, never()).compareAndSetDataSyncRevision(eq(PROJECT_CODE), eq(99L), eq(4));
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void updateRejectsRacingRevisionChanges() {
        TaskDefinition task = prepareDataSyncTask(ReleaseState.OFFLINE);
        when(taskDefinitionDao.queryByCodeForUpdate(99L)).thenReturn(task);
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("changed_sync");
        request.setRemark("updated");
        request.setExpectedRevision(4);
        request.setParameters(JSONUtils.parseObject(JSONUtils.toJsonString(validParameters()), SyncDefinition.class));

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verify(taskDefinitionDao).compareAndSetDataSyncRevision(PROJECT_CODE, 99L, 4);
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void updateSkipsUnchangedDefinitionsWithoutConsumingRevision() {
        TaskDefinition task = prepareDataSyncTask(ReleaseState.OFFLINE);
        when(taskDefinitionDao.queryByCodeForUpdate(99L)).thenReturn(task);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setRemark("original");
        request.setExpectedRevision(4);
        request.setParameters(JSONUtils.parseObject(JSONUtils.toJsonString(validParameters()), SyncDefinition.class));

        definitionService.updateTask(testUser(), PROJECT_CODE, 99L, request);

        verify(taskDefinitionDao, never()).compareAndSetDataSyncRevision(eq(PROJECT_CODE), eq(99L), eq(4));
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void publishRejectsStaleTaskVersion() {
        TaskDefinition task = taskDefinition(99L);
        task.setVersion(4);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.publish(testUser(), PROJECT_CODE, 99L, publication(3)));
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
                () -> definitionService.publish(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void publishCurrentVersionThroughWorkflowService() {
        TaskDefinition task = prepareDataSyncTask(ReleaseState.OFFLINE);
        when(taskDefinitionDao.queryByCode(99L)).thenReturn(task);
        definitionService.publish(testUser(), PROJECT_CODE, 99L, publication(4));
        verify(workflowDefinitionService).onlineWorkflowDefinition(any(), eq(PROJECT_CODE), eq(101L));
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

        assertEquals(ReleaseState.ONLINE, definitionService.getTask(new User(), PROJECT_CODE, 99L).getStatus());
    }

    @Test
    void taskListNeedsReadPermissionOnly() {
        when(taskDefinitionDao.queryDataSyncPage(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), isNull(), isNull(), isNull(), isNull())).thenReturn(new Page<>(1, 20));
        User user = new User();

        assertEquals(0, definitionService.listTasks(user, PROJECT_CODE, 1, 20, null, null, null, null)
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

        PageInfo<DataSyncTaskVO> result = definitionService.listTasks(new User(), PROJECT_CODE, 2, 20, null, null, null, null);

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

        DataSyncTaskVO task = definitionService.listTasks(new User(), PROJECT_CODE, 1, 20, null, null, null, null)
                .getTotalList().get(0);

        assertEquals("101", task.getWorkflowCode());
        assertEquals(ReleaseState.ONLINE, task.getStatus());
        verifyNoInteractions(workflowDefinitionDao, workflowTaskRelationDao);
    }

    @Test
    void overviewNormalizesLegacyModesAndIsolatesUnreadableTasks() {
        String prefix = "{\"scope\":\"SINGLE_TABLE\",\"definition\":{\"pipeline\":";
        when(taskDefinitionDao.queryDataSyncOverview(PROJECT_CODE)).thenReturn(Arrays.asList(
                overviewTask(prefix + "{\"execution.runtime-mode\":\" batch \"}}}", ReleaseState.ONLINE, 1),
                overviewTask(prefix + "{}}}", ReleaseState.ONLINE, 1),
                overviewTask(prefix + "{\"execution.runtime-mode\":\"BAD\"}}}", ReleaseState.ONLINE, 1)));
        when(taskInstanceDao.queryByProjectAndTaskType(any(), eq(PROJECT_CODE), eq("DATA_SYNC"),
                isNull(), any(int[].class), isNull()))
                .thenReturn(new Page<>(1, 5));

        DataSyncOverviewVO overview = definitionService.getOverview(testUser(), PROJECT_CODE);

        assertEquals(1, overview.getTaskTypes().get(2).getOffline());
        assertEquals(1, overview.getTaskTypes().get(2).getRealtime());
        assertEquals(1, overview.getUnreadableCount());
    }

    @Test
    void rejectsStaleAlertsWhenEditingThePipelineInTheSameRequest() {
        TaskDefinition task = prepareDataSyncTask(ReleaseState.OFFLINE);
        ObjectNode parameters = (ObjectNode) validParameters();
        parameters.put("alertRevision", 3);
        task.setTaskParams(parameters.toString());
        when(taskDefinitionDao.queryByCodeForUpdate(99L)).thenReturn(task);
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        request.setName("order_sync");
        request.setExpectedRevision(4);
        request.setExpectedAlertRevision(2);
        request.setWarningType("NONE");
        request.setParameters(JSONUtils.parseObject(validParameters().toString(), SyncDefinition.class));

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.updateTask(testUser(), PROJECT_CODE, 99L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        verify(taskDefinitionDao, never()).compareAndSetDataSyncRevision(PROJECT_CODE, 99L, 4);
        verifyNoInteractions(workflowDefinitionService);
    }

    @Test
    void alertUpdatesPreserveTheOriginalAndDoNotLoseTheRevision() {
        ObjectNode previous = (ObjectNode) validParameters();
        previous.put("warningType", "SUCCESS").put("warningGroupId", 10).put("alertRevision", 3);
        DataSyncTaskRequest request = new DataSyncTaskRequest();
        assertEquals(previous, DataSyncAlerts.merge(validParameters(), previous, request, id -> {}));
        request.setWarningType(" none ");
        request.setExpectedAlertRevision(3);
        JsonNode cleared = DataSyncAlerts.merge(validParameters(), previous, request, id -> {
            throw new AssertionError("NONE does not require a notification group");
        });
        assertEquals(4, cleared.path("alertRevision").asInt());
        assertEquals("NONE", cleared.path("warningType").asText());
        assertFalse(cleared.has("warningGroupId"));
        assertEquals(10, previous.path("warningGroupId").asInt());
        request.setWarningType("failure");
        request.setWarningGroupId(12);
        request.setExpectedAlertRevision(4);
        JsonNode enabled = DataSyncAlerts.merge(validParameters(), cleared, request, id -> assertEquals(12, id.intValue()));
        assertEquals(5, enabled.path("alertRevision").asInt());
        assertEquals("FAILURE", enabled.path("warningType").asText());
        assertEquals(12, enabled.path("warningGroupId").asInt());
    }
}
