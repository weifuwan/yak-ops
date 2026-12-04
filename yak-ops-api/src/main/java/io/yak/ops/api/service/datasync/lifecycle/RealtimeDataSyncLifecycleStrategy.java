package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.TaskInstanceService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.plugin.task.datasync.DataSyncRuntimeOptions;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Savepoint-aware lifecycle operations for unbounded DATA_SYNC executions. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeDataSyncLifecycleStrategy extends AbstractDataSyncLifecycleStrategy {

    private final TaskInstanceService taskInstanceService;
    private final DataSyncRecoveryPointDao recoveryPointDao;
    private final DataSyncExecutionReportService executionReportService;
    private final WorkflowDefinitionService workflowDefinitionService;
    private final WorkflowInstanceDao workflowInstanceDao;
    private final ExecutorService executorService;

    @Override
    public boolean supports(TaskExecuteType executeType) {
        return executeType == TaskExecuteType.STREAM;
    }

    @Override
    public Integer execute(DataSyncLifecycleContext context, DataSyncInstanceAction action) {
        switch (action) {
            case STOP:
                if (context.isSavepointEnabled()) {
                    stopWithSavepoint(context);
                } else {
                    stopWithoutSavepoint(context);
                }
                return null;
            case RESUME:
            case RECOVER_FAILURE:
                return recover(context);
            case RERUN:
                return rerun(context);
            default:
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "action");
        }
    }

    private void stopWithoutSavepoint(DataSyncLifecycleContext context) {
        DataSyncRecoveryPoint existing = context.getRecoveryPoint();
        if (existing != null && "CREATING".equals(existing.getState())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该实例的恢复点正在生成，请稍后刷新");
        }

        taskInstanceService.cancelStreamingDataSyncTask(
                context.getUser(), context.getProjectCode(), context.getTaskInstance().getId());
        log.info("Stopped realtime DATA_SYNC instance without creating a Savepoint, taskInstanceId={}",
                context.getTaskInstance().getId());
    }

    private void stopWithSavepoint(DataSyncLifecycleContext context) {
        int instanceId = context.getTaskInstance().getId();
        DataSyncRecoveryPoint existing = context.getRecoveryPoint();
        if (existing != null
                && "SAVEPOINT".equals(existing.getRecoveryType())
                && hasUsableRecoveryPoint(existing)) {
            // A retried stop request returns the already persisted Savepoint.
            return;
        }
        if (existing != null && "CREATING".equals(existing.getState())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该实例的恢复点正在生成，请稍后刷新");
        }

        DataSyncRecoveryPoint point = DataSyncRecoveryPoint.builder()
                .taskInstanceId(instanceId)
                .projectCode(context.getProjectCode())
                .taskCode(context.getTaskInstance().getTaskCode())
                .taskDefinitionVersion(context.getTaskInstance().getTaskDefinitionVersion())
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
                    context.getUser(), context.getProjectCode(), instanceId);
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
                            && hasUsableRecoveryPoint(persistedPoint)) {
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

    private Integer recover(DataSyncLifecycleContext context) {
        DataSyncRecoveryPoint recoveryPoint = context.getRecoveryPoint();
        if (!hasUsableRecoveryPoint(recoveryPoint)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该实例没有可用的恢复点，无法恢复执行");
        }
        WorkflowInstance workflow = context.getWorkflowInstance();
        ensureNoActiveWorkflow(workflow, workflowInstanceDao);
        Integer newWorkflowInstanceId = startStreamDataSyncInstance(context, recoveryPoint);
        if (!recoveryPointDao.markUsed(recoveryPoint.getId(), newWorkflowInstanceId)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "恢复点已被其他操作使用，请刷新实例状态");
        }
        recoveryPointDao.markAllAvailableSuperseded(context.getTaskInstance().getId());
        return newWorkflowInstanceId;
    }

    private Integer rerun(DataSyncLifecycleContext context) {
        WorkflowInstance workflow = context.getWorkflowInstance();
        ensureNoActiveWorkflow(workflow, workflowInstanceDao);
        Integer newWorkflowInstanceId = startStreamDataSyncInstance(context, null);
        recoveryPointDao.markAllAvailableSuperseded(context.getTaskInstance().getId());
        return newWorkflowInstanceId;
    }

    private Integer startStreamDataSyncInstance(
            DataSyncLifecycleContext context, DataSyncRecoveryPoint recoveryPoint) {
        WorkflowInstance sourceWorkflow = context.getWorkflowInstance();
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
                context.getUser(), context.getProjectCode(), sourceWorkflow, definition, startParams);
    }

    private static boolean hasUsableRecoveryPoint(DataSyncRecoveryPoint recoveryPoint) {
        return recoveryPoint != null
                && "AVAILABLE".equals(recoveryPoint.getState())
                && recoveryPoint.getRestorePath() != null
                && !recoveryPoint.getRestorePath().trim().isEmpty();
    }
}
