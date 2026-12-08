package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.ExecuteType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataSyncExecutorService;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.TaskInstanceService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.model.WorkflowInstanceSummaryDto;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.plugin.task.datasync.DataSyncRuntimeOptions;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Executes lifecycle operations for offline and realtime DATA_SYNC instances. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataSyncExecutorServiceImpl implements DataSyncExecutorService {

    private final TaskInstanceService taskInstanceService;
    private final DataSyncRecoveryPointDao recoveryPointDao;
    private final DataSyncExecutionReportService executionReportService;
    private final WorkflowDefinitionService workflowDefinitionService;
    private final WorkflowInstanceDao workflowInstanceDao;
    private final ExecutorService executorService;

    @Override
    public Integer execute(
            User user,
            TaskInstance instance,
            WorkflowInstance workflow,
            DataSyncRecoveryPoint recoveryPoint,
            DataSyncInstanceAction action,
            boolean savepointEnabled) {
        if (instance.getTaskExecuteType() == TaskExecuteType.BATCH) {
            return executeOffline(user, instance, workflow, action);
        }
        if (instance.getTaskExecuteType() == TaskExecuteType.STREAM) {
            return executeRealtime(user, instance, workflow, recoveryPoint, action, savepointEnabled);
        }
        throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "executeType");
    }

    private Integer executeOffline(
            User user, TaskInstance instance, WorkflowInstance workflow, DataSyncInstanceAction action) {
        if (workflow == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                    "实例缺少关联工作流：" + instance.getId());
        }
        switch (action) {
            case STOP:
                executorService.controlWorkflowInstance(user, workflow.getId(), ExecuteType.STOP);
                return null;
            case RESUME:
                ensureNoOtherActiveWorkflow(workflow);
                executorService.controlWorkflowInstance(
                        user, workflow.getId(), ExecuteType.RECOVER_SUSPENDED_PROCESS);
                return null;
            case RECOVER_FAILURE:
                ensureNoOtherActiveWorkflow(workflow);
                executorService.controlWorkflowInstance(
                        user, workflow.getId(), ExecuteType.START_FAILURE_TASK_PROCESS);
                return null;
            case RERUN:
                ensureNoOtherActiveWorkflow(workflow);
                executorService.controlWorkflowInstance(user, workflow.getId(), ExecuteType.REPEAT_RUNNING);
                return null;
            default:
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "action");
        }
    }

    private Integer executeRealtime(
            User user,
            TaskInstance instance,
            WorkflowInstance workflow,
            DataSyncRecoveryPoint recoveryPoint,
            DataSyncInstanceAction action,
            boolean savepointEnabled) {
        switch (action) {
            case STOP:
                if (savepointEnabled) {
                    stopWithSavepoint(user, instance, recoveryPoint);
                } else {
                    stopWithoutSavepoint(user, instance);
                }
                return null;
            case RESUME:
            case RECOVER_FAILURE:
                return recover(user, instance, workflow, recoveryPoint);
            case RERUN:
                return rerun(user, instance, workflow);
            default:
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "action");
        }
    }

    private void stopWithoutSavepoint(User user, TaskInstance instance) {
        if (recoveryPointDao.queryCreatingByTaskInstanceId(instance.getId()) != null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该实例的恢复点正在生成，请稍后刷新");
        }

        taskInstanceService.cancelStreamingDataSyncTask(
                user, instance.getProjectCode(), instance.getId());
        log.info("Submitted realtime DATA_SYNC cancellation without creating a Savepoint, taskInstanceId={}",
                instance.getId());
    }

    private void stopWithSavepoint(
            User user, TaskInstance instance, DataSyncRecoveryPoint recoveryPoint) {
        int instanceId = instance.getId();
        if (recoveryPointDao.queryCreatingByTaskInstanceId(instanceId) != null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该实例的恢复点正在生成，请稍后刷新");
        }
        if (recoveryPoint != null
                && "SAVEPOINT".equals(recoveryPoint.getRecoveryType())
                && recoveryPoint.isUsable()) {
            // A retried stop request returns the already persisted Savepoint.
            return;
        }

        DataSyncRecoveryPoint point = DataSyncRecoveryPoint.builder()
                .taskInstanceId(instanceId)
                .projectCode(instance.getProjectCode())
                .taskCode(instance.getTaskCode())
                .taskDefinitionVersion(instance.getTaskDefinitionVersion())
                .recoveryPointId("savepoint:" + java.util.UUID.randomUUID())
                .runtimeMode("LOCAL_MINICLUSTER")
                .recoveryType("SAVEPOINT")
                .state("CREATING")
                .createdAt(new Date())
                .build();
        if (!recoveryPointDao.insertPending(point)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "无法创建恢复点记录，请刷新实例状态后重试");
        }

        String restorePath = null;
        Date completedAt = null;
        try {
            restorePath = taskInstanceService.stopTaskWithSavepoint(
                    user, instance.getProjectCode(), instanceId);
            if (restorePath == null || restorePath.trim().isEmpty()) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                        "Flink 未返回可用的恢复点");
            }
            completedAt = new Date();
            DataSyncExecutionReportDetail report = null;
            try {
                report = executionReportService.getLatestReport(instanceId);
            } catch (RuntimeException reportException) {
                log.warn("Could not read the latest CDC report after Savepoint creation, taskInstanceId={}",
                        instanceId, reportException);
            }
            point.setExecutionId(report == null ? null : report.getExecutionId());
            point.setJobId(report == null ? null : report.getJobId());
            if (report != null && report.getDeploymentMode() != null) {
                point.setRuntimeMode(report.getDeploymentMode());
            }
            if (!recoveryPointDao.markAvailable(
                    point.getId(), restorePath, completedAt,
                    point.getExecutionId(), point.getJobId(), point.getRuntimeMode())) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                        "恢复点保存失败，请检查任务状态后重试");
            }
        } catch (RuntimeException exception) {
            if (restorePath != null && !restorePath.trim().isEmpty()) {
                try {
                    boolean persisted = recoveryPointDao.markAvailable(
                            point.getId(), restorePath,
                            completedAt == null ? new Date() : completedAt,
                            point.getExecutionId(), point.getJobId(), point.getRuntimeMode());
                    if (persisted) {
                        log.warn("Recovered Savepoint metadata after a transient persistence failure, "
                                        + "taskInstanceId={}, recoveryPointId={}",
                                instanceId, point.getRecoveryPointId());
                        return;
                    }
                    DataSyncRecoveryPoint persistedPoint = recoveryPointDao.queryByTaskInstanceId(instanceId);
                    if (persistedPoint != null
                            && point.getId().equals(persistedPoint.getId())
                            && persistedPoint.isUsable()) {
                        return;
                    }
                } catch (RuntimeException retryException) {
                    exception.addSuppressed(retryException);
                    log.error("Savepoint was created but recovery metadata could not be persisted, "
                                    + "taskInstanceId={}, recoveryPointId={}, restorePath={}",
                            instanceId, point.getRecoveryPointId(), restorePath, retryException);
                }
            }
            try {
                if (point.getId() != null && !recoveryPointDao.markFailed(point.getId())) {
                    log.warn("Could not mark failed Savepoint attempt, taskInstanceId={}, recoveryPointId={}",
                            instanceId, point.getRecoveryPointId());
                }
            } catch (RuntimeException persistenceException) {
                exception.addSuppressed(persistenceException);
                log.error("Could not persist failed Savepoint state, taskInstanceId={}",
                        instanceId, persistenceException);
            }
            throw exception;
        }
    }

    private Integer recover(
            User user, TaskInstance instance, WorkflowInstance workflow, DataSyncRecoveryPoint recoveryPoint) {
        if (recoveryPoint == null || !recoveryPoint.isUsable()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该实例没有可用的恢复点，无法恢复执行");
        }
        ensureNoOtherActiveWorkflow(workflow);
        Integer newWorkflowInstanceId = startStreamDataSyncInstance(user, instance, workflow, recoveryPoint);
        if (!recoveryPointDao.markUsed(recoveryPoint.getId(), newWorkflowInstanceId)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "恢复点已被其他操作使用，请刷新实例状态");
        }
        recoveryPointDao.markAllAvailableSuperseded(instance.getId());
        return newWorkflowInstanceId;
    }

    private Integer rerun(User user, TaskInstance instance, WorkflowInstance workflow) {
        ensureNoOtherActiveWorkflow(workflow);
        Integer newWorkflowInstanceId = startStreamDataSyncInstance(user, instance, workflow, null);
        recoveryPointDao.markAllAvailableSuperseded(instance.getId());
        return newWorkflowInstanceId;
    }

    private void ensureNoOtherActiveWorkflow(WorkflowInstance sourceWorkflow) {
        if (sourceWorkflow == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                    "实例缺少关联工作流");
        }
        boolean hasOtherActiveWorkflow = workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                sourceWorkflow.getWorkflowDefinitionCode(),
                WorkflowExecutionStatus.NOT_TERMINAL_STATES).stream()
                .anyMatch(instance -> !Objects.equals(instance.getId(), sourceWorkflow.getId()));
        if (hasOtherActiveWorkflow) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该数据同步任务已有其他运行中的实例，请先停止当前实例");
        }
    }

    private Integer startStreamDataSyncInstance(
            User user,
            TaskInstance instance,
            WorkflowInstance sourceWorkflow,
            DataSyncRecoveryPoint recoveryPoint) {
        WorkflowDefinition definition = workflowDefinitionService.queryWorkflowDefinitionThrowExceptionIfNotFound(
                sourceWorkflow.getWorkflowDefinitionCode(), sourceWorkflow.getWorkflowDefinitionVersion());
        Map<String, String> startParams;
        if (recoveryPoint == null) {
            startParams = Collections.emptyMap();
        } else {
            startParams = new LinkedHashMap<>();
            startParams.put(DataSyncRuntimeOptions.RESTORE_PATH, recoveryPoint.getRestorePath());
            startParams.put(DataSyncRuntimeOptions.RECOVERY_POINT_ID, recoveryPoint.getRecoveryPointId());
        }
        return executorService.triggerDataSyncWorkflowInstance(
                user, instance.getProjectCode(), sourceWorkflow, definition, startParams);
    }
}
