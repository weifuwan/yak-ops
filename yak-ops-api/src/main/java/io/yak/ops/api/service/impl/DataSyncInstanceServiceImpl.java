package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.DataSyncType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataSyncExecutorService;
import io.yak.ops.api.service.DataSyncInstanceService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataSyncDefinitionVO;
import io.yak.ops.api.vo.DataSyncExecutionReportVO;
import io.yak.ops.api.vo.DataSyncExecutionStatsVO;
import io.yak.ops.api.vo.DataSyncInstanceActionResultVO;
import io.yak.ops.api.vo.DataSyncInstanceVO;
import io.yak.ops.api.vo.DataSyncMetricsSnapshotVO;
import io.yak.ops.api.vo.DataSyncOffsetPointVO;
import io.yak.ops.api.vo.DataSyncTableReportVO;
import io.yak.ops.api.vo.DataSyncTaskExecutionStateVO;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSyncOffsetPoint;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.model.DataSyncExecutionDailyRow;
import io.yak.ops.dao.model.DataSyncTaskWorkflowRow;
import io.yak.ops.dao.repository.DataSyncRecoveryPointDao;
import io.yak.ops.dao.repository.TaskDefinitionDao;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.dao.repository.WorkflowDefinitionDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.extract.master.transportor.DataSyncTableMetrics;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;
import io.yak.ops.service.datasync.model.DataSyncExecutionReportDetail;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataSyncInstanceServiceImpl implements DataSyncInstanceService {

    private static final String TASK_TYPE = "DATA_SYNC";
    private static final int MAX_EXECUTION_STATE_TASK_CODES = 100;

    private final ProjectService projectService;
    private final TaskDefinitionDao taskDefinitionDao;
    private final TaskInstanceDao taskInstanceDao;
    private final WorkflowDefinitionDao workflowDefinitionDao;
    private final WorkflowInstanceDao workflowInstanceDao;
    private final DataSyncExecutionReportService dataSyncExecutionReportService;
    private final DataSyncRecoveryPointDao dataSyncRecoveryPointDao;
    private final DataSyncExecutorService dataSyncExecutorService;

    @Override
    public DataSyncExecutionStatsVO getExecutionStats(User user, long projectCode,
                                                      LocalDate startDate, LocalDate endDate) {
        authorizeRead(user, projectCode);
        if (startDate == null || endDate == null || startDate.isAfter(endDate)
                || endDate.isAfter(LocalDate.now()) || ChronoUnit.DAYS.between(startDate, endDate) > 89) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "dateRange");
        }

        ZoneId zone = ZoneId.systemDefault();
        Date startTime = Date.from(startDate.atStartOfDay(zone).toInstant());
        Date endTime = Date.from(endDate.plusDays(1).atStartOfDay(zone).toInstant());
        Map<String, DataSyncExecutionStatsVO.Daily> days = new LinkedHashMap<>();
        for (DataSyncExecutionDailyRow row : taskInstanceDao.queryDataSyncDailyExecution(
                projectCode, startTime, endTime)) {
            if (row.getBucketDate() == null || row.getExecuteType() == null || row.getState() == null) {
                continue;
            }
            String type = row.getExecuteType() == TaskExecuteType.BATCH.getCode() ? "OFFLINE"
                    : row.getExecuteType() == TaskExecuteType.STREAM.getCode() ? "REALTIME" : "UNKNOWN";
            String key = row.getBucketDate() + ":" + type;
            DataSyncExecutionStatsVO.Daily daily = days.computeIfAbsent(key,
                    ignored -> DataSyncExecutionStatsVO.Daily.builder()
                            .date(row.getBucketDate())
                            .syncType(type)
                            .build());
            long count = row.getInstanceCount();
            daily.setExecutionCount(daily.getExecutionCount() + count);
            TaskExecutionStatus state = TaskExecutionStatus.of(row.getState());
            switch (state) {
                case SUCCESS:
                case FORCED_SUCCESS:
                    daily.setSucceededCount(daily.getSucceededCount() + count);
                    break;
                case FAILURE:
                case NEED_FAULT_TOLERANCE:
                    daily.setFailedCount(daily.getFailedCount() + count);
                    break;
                case KILL:
                    daily.setStoppedCount(daily.getStoppedCount() + count);
                    break;
                case RUNNING_EXECUTION:
                    daily.setRunningCount(daily.getRunningCount() + count);
                    break;
                case PAUSE:
                    daily.setPausedCount(daily.getPausedCount() + count);
                    break;
                default:
                    daily.setQueuedCount(daily.getQueuedCount() + count);
                    break;
            }
        }
        List<DataSyncExecutionStatsVO.Daily> rows = new ArrayList<>(days.values());
        rows.sort(Comparator.comparing(DataSyncExecutionStatsVO.Daily::getDate)
                .thenComparing(DataSyncExecutionStatsVO.Daily::getSyncType));
        return DataSyncExecutionStatsVO.builder()
                .startDate(startDate.toString())
                .endDate(endDate.toString())
                .days(rows)
                .build();
    }

    @Override
    public PageInfo<DataSyncInstanceVO> listInstances(
                                                      User user, long projectCode, int pageNo, int pageSize,
                                                      Long taskCode, TaskExecutionStatus status,
                                                      DataSyncType syncType) {
        authorizeRead(user, projectCode);
        if (taskCode != null) {
            requireTask(projectCode, taskCode, true);
        }
        IPage<TaskInstance> instances = taskInstanceDao.queryDataSyncExecutionAttempts(
                new Page<>(pageNo, pageSize), projectCode, TASK_TYPE, taskCode,
                status == null ? null : new int[]{status.getCode()},
                syncType == null ? null : syncType.toTaskExecuteType());
        List<DataSyncInstanceVO> rows = toInstanceVOs(instances.getRecords());
        PageInfo<DataSyncInstanceVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) instances.getTotal());
        return result;
    }

    @Override
    public List<DataSyncInstanceVO> latestInstances(User user, long projectCode,
                                                    List<Long> taskCodes, boolean activeOnly) {
        authorizeRead(user, projectCode);
        if (taskCodes == null || taskCodes.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> requested = new HashSet<>(taskCodes);
        if (requested.contains(null)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }
        List<TaskDefinition> definitions = taskDefinitionDao.queryByCodes(requested);
        if (definitions.size() != requested.size() || definitions.stream()
                .anyMatch(definition -> definition.getProjectCode() != projectCode
                        || !TASK_TYPE.equals(definition.getTaskType()))) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        int[] states = activeOnly ? new int[]{
                TaskExecutionStatus.SUBMITTED_SUCCESS.getCode(),
                TaskExecutionStatus.DISPATCH.getCode(),
                TaskExecutionStatus.RUNNING_EXECUTION.getCode(),
                TaskExecutionStatus.DELAY_EXECUTION.getCode()} : null;
        return toInstanceVOs(taskInstanceDao.queryLatestByTaskCodes(
                projectCode, TASK_TYPE, new ArrayList<>(requested), states));
    }

    @Override
    public List<DataSyncTaskExecutionStateVO> latestExecutionStates(User user, long projectCode,
                                                                    List<Long> taskCodes) {
        authorizeRead(user, projectCode);
        if (taskCodes == null || taskCodes.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> requested = new LinkedHashSet<>(taskCodes);
        if (requested.contains(null) || requested.size() > MAX_EXECUTION_STATE_TASK_CODES) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskCodes");
        }
        List<Long> requestedCodes = new ArrayList<>(requested);

        // Resolve and validate the task-to-workflow relationship in one project-scoped query.
        List<DataSyncTaskWorkflowRow> mappings =
                taskDefinitionDao.queryDataSyncWorkflowCodes(projectCode, TASK_TYPE, requestedCodes);
        Map<Long, Long> workflowCodeByTask = new LinkedHashMap<>();
        for (DataSyncTaskWorkflowRow mapping : mappings) {
            if (mapping == null || mapping.getTaskCode() == null || mapping.getWorkflowCode() == null
                    || !requested.contains(mapping.getTaskCode())
                    || workflowCodeByTask.putIfAbsent(mapping.getTaskCode(), mapping.getWorkflowCode()) != null) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
        }
        if (workflowCodeByTask.size() != requested.size()) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }

        List<Long> workflowCodes = new ArrayList<>(new LinkedHashSet<>(workflowCodeByTask.values()));
        List<TaskInstance> latestTaskInstances = taskInstanceDao.queryLatestByTaskCodes(
                projectCode, TASK_TYPE, requestedCodes, null);

        // Reuse the batch projection so every instance receives its actual Workflow and
        // RecoveryPoint metadata. This keeps the list endpoint aligned with instance detail
        // without introducing per-row queries.
        Map<Long, DataSyncInstanceVO> taskInstancesByCode = toInstanceVOs(latestTaskInstances).stream()
                .collect(Collectors.toMap(
                        instance -> Long.valueOf(instance.getDefinitionId()),
                        Function.identity()));

        List<WorkflowInstance> latestWorkflows =
                workflowInstanceDao.queryLatestByWorkflowDefinitionCodes(projectCode, workflowCodes);
        Map<Long, WorkflowInstance> latestWorkflowByCode = latestWorkflows.stream()
                .collect(Collectors.toMap(
                        WorkflowInstance::getWorkflowDefinitionCode,
                        Function.identity()));
        Map<Long, DataSyncTaskExecutionStateVO.WorkflowState> workflowsByCode = latestWorkflows.stream()
                .collect(Collectors.toMap(
                        WorkflowInstance::getWorkflowDefinitionCode,
                        workflow -> DataSyncTaskExecutionStateVO.WorkflowState.builder()
                                .id(workflow.getId())
                                .workflowDefinitionCode(workflow.getWorkflowDefinitionCode())
                                .state(workflow.getState())
                                .startTime(workflow.getStartTime())
                                .endTime(workflow.getEndTime())
                                .build()));

        List<DataSyncTaskExecutionStateVO> result = new ArrayList<>(requestedCodes.size());
        for (Long taskCode : requestedCodes) {
            Long workflowCode = workflowCodeByTask.get(taskCode);
            DataSyncInstanceVO taskInstance = taskInstancesByCode.get(taskCode);
            WorkflowInstance latestWorkflow = latestWorkflowByCode.get(workflowCode);

            // A newer workflow may have been submitted before its TaskInstance exists.
            // Never expose operations from the previous execution in that transition window.
            if (taskInstance != null
                    && (latestWorkflow == null
                            || !Objects.equals(taskInstance.getWorkflowInstanceId(), latestWorkflow.getId()))) {
                taskInstance.setAvailableActions(Collections.emptyList());
            }

            result.add(DataSyncTaskExecutionStateVO.builder()
                    .taskCode(String.valueOf(taskCode))
                    .workflow(workflowsByCode.get(workflowCode))
                    .taskInstance(taskInstance)
                    .build());
        }
        return result;
    }

    @Override
    public DataSyncInstanceVO getInstance(User user, long projectCode, int instanceId) {
        TaskInstance instance = requireInstance(user, projectCode, instanceId);
        TaskInstance latestAttempt = taskInstanceDao.queryByWorkflowInstanceIdAndTaskCode(
                instance.getWorkflowInstanceId(), instance.getTaskCode());
        instance.setCurrentAttempt(latestAttempt != null
                && Objects.equals(latestAttempt.getId(), instance.getId()));
        return toInstanceVOs(Collections.singletonList(instance)).get(0);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataSyncInstanceActionResultVO performInstanceAction(
            User user, long projectCode, int instanceId, DataSyncInstanceAction action, boolean savepoint) {
        authorizeWrite(user, projectCode);
        if (action == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "action");
        }

        TaskInstance instance = taskInstanceDao.queryByIdForUpdateWithAttempt(instanceId);
        if (instance == null || instance.getProjectCode() != projectCode
                || !TASK_TYPE.equals(instance.getTaskType())) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (instance.getFlag() == Flag.NO || Boolean.FALSE.equals(instance.getCurrentAttempt())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "历史执行尝试不能执行操作，请选择当前执行尝试");
        }
        TaskDefinition lockedDefinition = taskDefinitionDao.queryByCodeForUpdate(instance.getTaskCode());
        if (lockedDefinition == null || lockedDefinition.getProjectCode() != projectCode
                || !TASK_TYPE.equals(lockedDefinition.getTaskType())) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        WorkflowInstance workflow = instance.getWorkflowInstanceId() > 0
                ? workflowInstanceDao.queryById(instance.getWorkflowInstanceId())
                : null;
        WorkflowDefinition taskWorkflow = workflow == null ? null
                : workflowDefinitionDao.queryByCode(workflow.getWorkflowDefinitionCode()).orElse(null);
        ReleaseState taskReleaseState = lockedDefinition.getFlag() != Flag.YES
                || taskWorkflow == null
                || taskWorkflow.getFlag() != Flag.YES
                || taskWorkflow.getProjectCode() != projectCode
                || !("data_sync_" + lockedDefinition.getCode()).equals(taskWorkflow.getName())
                ? null
                : taskWorkflow.getReleaseState();
        DataSyncRecoveryPoint recoveryPoint = instance.getTaskExecuteType() == TaskExecuteType.STREAM
                ? dataSyncRecoveryPointDao.queryByTaskInstanceId(instanceId)
                : null;
        boolean recoveryPointAvailable = recoveryPoint != null && recoveryPoint.isUsable();

        List<DataSyncInstanceAction> availableActions = availableActions(
                instance, workflow, taskReleaseState, recoveryPointAvailable);
        if (!availableActions.contains(action)) {
            String message = action != DataSyncInstanceAction.STOP && taskReleaseState != ReleaseState.ONLINE
                    ? "任务已下线，不能执行恢复或重新运行操作，请先上线"
                    : "当前实例状态不允许执行操作：" + action;
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
        }

        Integer newWorkflowInstanceId = dataSyncExecutorService.execute(
                user, instance, workflow, recoveryPoint, action, savepoint);

        return DataSyncInstanceActionResultVO.builder()
                .action(action)
                .sourceInstanceId(instanceId)
                .newWorkflowInstanceId(newWorkflowInstanceId)
                .build();
    }

    @Override
    public DataSyncExecutionReportVO getInstanceReport(User user, long projectCode, int instanceId) {
        requireInstance(user, projectCode, instanceId);
        DataSyncExecutionReportDetail report = dataSyncExecutionReportService.getLatestReport(instanceId);
        log.info(
                "Loaded data sync instance report for API response, projectCode={}, taskInstanceId={}, reportFound={}, executionId={}, metricsState={}, finalized={}, tableCount={}, tables={}",
                projectCode,
                instanceId,
                report != null,
                report == null ? null : report.getExecutionId(),
                report == null ? null : report.getMetricsState(),
                report == null ? null : report.isFinalized(),
                report == null || report.getTables() == null ? 0 : report.getTables().size(),
                report == null ? null : report.getTables());
        DataSyncExecutionReportVO result = toExecutionReportVO(report);
        log.info(
                "Mapped data sync instance report to API VO, taskInstanceId={}, reportFound={}, metricsState={}, finalSnapshot={}, tableCount={}, tables={}",
                instanceId,
                result != null,
                result == null ? null : result.getMetricsState(),
                result == null ? null : result.getFinalSnapshot(),
                result == null || result.getTables() == null ? 0 : result.getTables().size(),
                result == null ? null : result.getTables());
        return result;
    }

    private static DataSyncExecutionReportVO toExecutionReportVO(DataSyncExecutionReportDetail report) {
        if (report == null) {
            return null;
        }
        List<DataSyncTableReportVO> tables = report.getTables() == null
                ? Collections.emptyList()
                : report.getTables().stream().map(DataSyncInstanceServiceImpl::toTableReportVO)
                        .collect(Collectors.toList());
        return DataSyncExecutionReportVO.builder()
                .executionId(report.getExecutionId())
                .jobId(report.getJobId())
                .deploymentMode(report.getDeploymentMode())
                .clusterId(report.getClusterId())
                .executionState(report.getExecutionState())
                .metricsState(report.getMetricsState())
                .latestSequence(report.getLatestSequence())
                .finalSequence(report.getFinalSequence())
                .latestCollectedAt(report.getLatestCollectedAt())
                .finalCollectedAt(report.getFinalCollectedAt())
                .finalized(report.isFinalized())
                .metricsError(report.getMetricsError())
                .latestSnapshot(toMetricsSnapshotVO(report.getLatestSnapshot()))
                .finalSnapshot(toMetricsSnapshotVO(report.getFinalSnapshot()))
                .tables(tables)
                .offsetPoints(toOffsetPointVO(report.getOffsetPoints()))
                .build();
    }

    private static List<DataSyncOffsetPointVO> toOffsetPointVO(List<DataSyncOffsetPoint> points) {
        if (points == null || points.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, BigDecimal> initialPositions = new LinkedHashMap<>();
        List<DataSyncOffsetPointVO> result = new ArrayList<>(points.size());
        for (DataSyncOffsetPoint point : points) {
            if (point == null || point.getPositionValue() == null) {
                continue;
            }
            String sourceKey = point.getSourceKey() == null ? "default" : point.getSourceKey();
            BigDecimal initial = initialPositions.computeIfAbsent(sourceKey, key -> point.getPositionValue());
            BigDecimal position = point.getPositionValue();
            result.add(DataSyncOffsetPointVO.builder()
                    .sourceKey(sourceKey)
                    .offsetType(point.getOffsetType())
                    .displayValue(point.getDisplayValue())
                    .positionValue(position.toPlainString())
                    .positionDelta(position.subtract(initial).toPlainString())
                    .unit(point.getPositionUnit())
                    .sequence(point.getSequence())
                    .collectedAt(point.getCollectedAt())
                    .build());
        }
        return result;
    }

    private static DataSyncMetricsSnapshotVO toMetricsSnapshotVO(DataSyncExecutionMetrics metrics) {
        if (metrics == null) {
            return null;
        }
        return DataSyncMetricsSnapshotVO.builder()
                .readRecords(metrics.getReadRecords())
                .snapshotRecords(metrics.getSnapshotRecords())
                .incrementalRecords(metrics.getIncrementalRecords())
                .insertRecords(metrics.getInsertRecords())
                .updateRecords(metrics.getUpdateRecords())
                .deleteRecords(metrics.getDeleteRecords())
                .committedRecords(metrics.getCommittedRecords())
                .ddlEvents(metrics.getDdlEvents())
                .errorRecords(metrics.getErrorRecords())
                .build();
    }

    private static DataSyncTableReportVO toTableReportVO(DataSyncTableMetrics metrics) {
        return DataSyncTableReportVO.builder()
                .sourceTable(metrics.getSourceTable())
                .sinkTable(metrics.getSinkTable())
                .metricsState(metrics.getMetricsState())
                .readRecords(metrics.getReadRecords())
                .snapshotRecords(metrics.getSnapshotRecords())
                .incrementalRecords(metrics.getIncrementalRecords())
                .insertRecords(metrics.getInsertRecords())
                .updateRecords(metrics.getUpdateRecords())
                .deleteRecords(metrics.getDeleteRecords())
                .committedRecords(metrics.getCommittedRecords())
                .ddlEvents(metrics.getDdlEvents())
                .build();
    }

    @Override
    public DataSyncDefinitionVO getInstanceDefinition(User user, long projectCode, int instanceId) {
        TaskInstance instance = requireInstance(user, projectCode, instanceId);
        TaskDefinition definition = taskDefinitionDao.findTaskDefinition(
                instance.getTaskCode(), instance.getTaskDefinitionVersion());
        if (definition == null) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, instance.getTaskCode());
        }
        return new DataSyncDefinitionVO(String.valueOf(definition.getCode()), definition.getVersion(),
                definition.getName(), definition.getTaskType(),
                JSONUtils.parseObject(definition.getTaskParams()));
    }


    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private TaskDefinition requireTask(long projectCode, long taskCode, boolean includeArchived) {
        TaskDefinition task = taskDefinitionDao.queryByCode(taskCode);
        if (task == null || task.getProjectCode() != projectCode || !TASK_TYPE.equals(task.getTaskType())
                || (!includeArchived && task.getFlag() == Flag.NO)) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, taskCode);
        }
        return task;
    }

    private TaskInstance requireInstance(User user, long projectCode, int instanceId) {
        authorizeRead(user, projectCode);
        TaskInstance instance = taskInstanceDao.queryById(instanceId);
        if (instance == null || !Objects.equals(instance.getProjectCode(), projectCode)
                || !TASK_TYPE.equals(instance.getTaskType())) {
            throw new ServiceException(Status.TASK_INSTANCE_NOT_EXISTS, instanceId);
        }
        return instance;
    }

    private List<DataSyncInstanceVO> toInstanceVOs(List<TaskInstance> instances) {
        Set<Integer> workflowIds = instances.stream()
                .map(TaskInstance::getWorkflowInstanceId)
                .filter(id -> id > 0)
                .collect(Collectors.toSet());
        Map<Integer, WorkflowInstance> workflows = workflowIds.isEmpty() ? Collections.emptyMap()
                : workflowInstanceDao.queryByIds(workflowIds).stream()
                        .collect(Collectors.toMap(WorkflowInstance::getId, Function.identity()));
        Set<Long> workflowDefinitionCodes = workflows.values().stream()
                .map(WorkflowInstance::getWorkflowDefinitionCode)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, WorkflowDefinition> workflowDefinitions = workflowDefinitionCodes.isEmpty()
                ? Collections.emptyMap()
                : workflowDefinitionDao.queryByCodes(workflowDefinitionCodes).stream()
                        .collect(Collectors.toMap(WorkflowDefinition::getCode, Function.identity()));

        List<Integer> instanceIds = instances.stream()
                .map(TaskInstance::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        Map<Integer, DataSyncRecoveryPoint> recoveryPoints = new HashMap<>();
        if (!instanceIds.isEmpty()) {
            dataSyncRecoveryPointDao.queryByTaskInstanceIds(instanceIds).forEach(point -> {
                DataSyncRecoveryPoint existing = recoveryPoints.get(point.getTaskInstanceId());
                if (existing == null
                        || (point.isUsable() && !existing.isUsable())) {
                    recoveryPoints.put(point.getTaskInstanceId(), point);
                }
            });
        }
        Map<Integer, String> executionReports = dataSyncExecutionReportService
                .getLatestExecutionReports(instanceIds);
        if (executionReports == null) {
            executionReports = Collections.emptyMap();
        }
        final Map<Integer, String> executionReportByInstance = executionReports;

        return instances.stream()
                .map(instance -> {
                    WorkflowInstance workflow = workflows.get(instance.getWorkflowInstanceId());
                    WorkflowDefinition taskWorkflow = workflow == null
                            ? null : workflowDefinitions.get(workflow.getWorkflowDefinitionCode());
                    if (taskWorkflow != null
                            && (taskWorkflow.getProjectCode() != instance.getProjectCode()
                                    || taskWorkflow.getFlag() != Flag.YES
                                    || !("data_sync_" + instance.getTaskCode()).equals(taskWorkflow.getName()))) {
                        taskWorkflow = null;
                    }
                    return toInstanceVO(
                            instance,
                            workflow,
                            taskWorkflow,
                            recoveryPoints.get(instance.getId()),
                            executionReportByInstance.get(instance.getId()));
                })
                .collect(Collectors.toList());
    }

    private DataSyncInstanceVO toInstanceVO(
            TaskInstance instance,
            WorkflowInstance workflow,
            WorkflowDefinition taskWorkflow,
            DataSyncRecoveryPoint recoveryPoint,
            String executionReport) {
        boolean stream = instance.getTaskExecuteType() == TaskExecuteType.STREAM;
        boolean recoveryRequired = stream && (instance.getState() == TaskExecutionStatus.KILL
                || instance.getState() == TaskExecutionStatus.PAUSE
                || instance.getState() == TaskExecutionStatus.FAILURE
                || instance.getState() == TaskExecutionStatus.NEED_FAULT_TOLERANCE);
        ReleaseState taskReleaseState = taskWorkflow == null ? null : taskWorkflow.getReleaseState();
        List<DataSyncInstanceAction> availableActions = availableActions(
                instance, workflow, taskReleaseState, recoveryPoint != null && recoveryPoint.isUsable());
        return DataSyncInstanceVO.builder()
                .id(String.valueOf(instance.getId()))
                .currentAttempt(instance.getFlag() != Flag.NO)
                .definitionId(String.valueOf(instance.getTaskCode()))
                .taskName(instance.getName())
                .definitionVersion(instance.getTaskDefinitionVersion())
                .taskType(TASK_TYPE)
                .executeType(instance.getTaskExecuteType())
                .triggerType(workflow == null
                        ? (stream ? "MANUAL" : null)
                        : (workflow.getCommandType() == null ? null : workflow.getCommandType().name()))
                .scheduledTime(workflow == null ? null : workflow.getScheduleTime())
                .status(instance.getState())
                .workflowStatus(workflow == null ? null : workflow.getState())
                .availableActions(availableActions)
                .currentAttempt(instance.getCurrentAttempt() == null
                        ? instance.getFlag() != Flag.NO : instance.getCurrentAttempt())
                .recoveryPointAvailable(recoveryPoint != null && recoveryPoint.isUsable())
                .recoveryPointTime(recoveryPoint == null
                        ? null
                        : (recoveryPoint.getCompletedAt() == null
                                ? recoveryPoint.getCreatedAt() : recoveryPoint.getCompletedAt()))
                .recoveryPointUsedByWorkflowInstanceId(recoveryPoint == null
                        ? null : recoveryPoint.getUsedByWorkflowInstanceId())
                .recoveryPointUsedByInstanceId(recoveryPoint == null
                        ? null : recoveryPoint.getUsedByInstanceId())
                .recoveryUnavailableReason(recoveryUnavailableReason(recoveryRequired, recoveryPoint))
                .executionReport(executionReport)
                .createTime(instance.getFirstSubmitTime())
                .startTime(instance.getStartTime())
                .endTime(instance.getEndTime())
                .runtimeEngine("FLINK")
                .runtimeId(instance.getAppLink())
                .host(instance.getHost())
                .workflowInstanceId(instance.getWorkflowInstanceId() > 0
                        ? instance.getWorkflowInstanceId()
                        : null)
                .build();
    }


    private static List<DataSyncInstanceAction> availableActions(
            TaskInstance instance,
            WorkflowInstance workflow,
            ReleaseState taskReleaseState,
            boolean recoveryPointAvailable) {
        if (instance == null || instance.getState() == null
                || instance.getFlag() == Flag.NO
                || Boolean.FALSE.equals(instance.getCurrentAttempt())
                || workflow == null || workflow.getState() == null
                || workflow.getState() == WorkflowExecutionStatus.FAILOVER) {
            return Collections.emptyList();
        }

        List<DataSyncInstanceAction> actions = new ArrayList<>();
        WorkflowExecutionStatus workflowState = workflow.getState();
        if (instance.getTaskExecuteType() == TaskExecuteType.STREAM) {
            appendStreamActions(instance, workflowState, recoveryPointAvailable, actions);
        } else if (instance.getTaskExecuteType() == TaskExecuteType.BATCH) {
            if (workflowState.isCanStop()) {
                actions.add(DataSyncInstanceAction.STOP);
            } else if (workflowState.isFinalState()) {
                actions.add(DataSyncInstanceAction.RERUN);
            }
        }

        if (taskReleaseState != ReleaseState.ONLINE) {
            actions.removeIf(action -> action != DataSyncInstanceAction.STOP);
        }
        return actions;
    }

    private static void appendStreamActions(
            TaskInstance instance,
            WorkflowExecutionStatus workflowState,
            boolean recoveryPointAvailable,
            List<DataSyncInstanceAction> actions) {
        TaskExecutionStatus status = instance.getState();
        if (status.shouldFailover()) {
            if (workflowState.isCanStop() && StringUtils.isNotBlank(instance.getHost())) {
                actions.add(DataSyncInstanceAction.STOP);
            }
            return;
        }

        if (status.isKill() && workflowState.isStopped()) {
            if (recoveryPointAvailable) {
                actions.add(DataSyncInstanceAction.RESUME);
            }
            actions.add(DataSyncInstanceAction.RERUN);
        } else if (status.isPause() && workflowState.isPaused()) {
            if (recoveryPointAvailable) {
                actions.add(DataSyncInstanceAction.RESUME);
            }
            actions.add(DataSyncInstanceAction.RERUN);
        } else if (status.isFailure() && workflowState.isFailure()) {
            if (recoveryPointAvailable) {
                actions.add(DataSyncInstanceAction.RECOVER_FAILURE);
            }
            actions.add(DataSyncInstanceAction.RERUN);
        } else if ((status.isSuccess() || status.isForceSuccess()) && workflowState.isSuccess()) {
            actions.add(DataSyncInstanceAction.RERUN);
        }
    }

    private static String recoveryUnavailableReason(
            boolean recoveryRequired, DataSyncRecoveryPoint recoveryPoint) {
        if (!recoveryRequired) {
            return null;
        }
        if (recoveryPoint == null) {
            return "当前实例没有可用恢复点";
        }
        if ("CREATING".equals(recoveryPoint.getState())) {
            return "恢复点正在生成";
        }
        if ("FAILED".equals(recoveryPoint.getState())) {
            return "恢复点生成失败";
        }
        if ("USED".equals(recoveryPoint.getState())) {
            return "恢复点已使用";
        }
        if ("SUPERSEDED".equals(recoveryPoint.getState())) {
            return "恢复点已被新实例替代";
        }
        if ("EXPIRED".equals(recoveryPoint.getState())) {
            return "恢复点已过期";
        }
        if ("AVAILABLE".equals(recoveryPoint.getState()) && !recoveryPoint.isUsable()) {
            return "恢复点路径不可用";
        }
        return "当前实例没有可用恢复点";
    }
}
