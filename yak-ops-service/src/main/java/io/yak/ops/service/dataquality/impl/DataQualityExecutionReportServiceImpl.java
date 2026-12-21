package io.yak.ops.service.dataquality.impl;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityReportType;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.extract.master.transportor.DataQualityRuleResultReport;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;
import io.yak.ops.service.dataquality.DataQualityExecutionReportService;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataQualityExecutionReportServiceImpl extends BaseServiceImpl
        implements
            DataQualityExecutionReportService {

    private static final int SUPPORTED_PROTOCOL_VERSION = 1;
    private static final String TASK_TYPE = "DATA_QUALITY";
    private static final int MAX_RULE_RESULTS = 1000;

    private final QualityExecutionDao qualityExecutionDao;
    private final QualityRuleExecutionDao qualityRuleExecutionDao;
    private final QualityMonitorDao qualityMonitorDao;
    private final TaskInstanceDao taskInstanceDao;
    private final WorkflowInstanceDao workflowInstanceDao;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityReportAck acceptReport(DataQualityReportRequest request) {
        String validationError = validateRequest(request);
        if (validationError != null) {
            return rejected(request, validationError);
        }
        TaskInstance taskInstance = taskInstanceDao.queryByIdForUpdate(request.getTaskInstanceId());
        if (taskInstance == null || !TASK_TYPE.equals(taskInstance.getTaskType())
                || taskInstance.getProjectCode() == null
                || taskInstance.getProjectCode().longValue() != request.getProjectCode().longValue()) {
            return rejected(request, "Task instance is not a DATA_QUALITY task in the reported project");
        }
        if (request.getWorkflowInstanceId() != null && taskInstance.getWorkflowInstanceId() > 0
                && taskInstance.getWorkflowInstanceId() != request.getWorkflowInstanceId()) {
            return rejected(request, "Reported workflow instance does not match the task instance");
        }
        JsonNode params = parseTaskParams(taskInstance.getTaskParams());
        Long paramsMonitorId = jsonLong(params, "monitorId");
        if (paramsMonitorId != null && request.getMonitorId() != null
                && !paramsMonitorId.equals(request.getMonitorId())) {
            return rejected(request, "Reported monitor does not match the task snapshot");
        }
        Long monitorId = request.getMonitorId() != null ? request.getMonitorId() : paramsMonitorId;
        if (monitorId == null || monitorId <= 0) {
            return rejected(request, "Monitor identity is required");
        }
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCode(
                monitorId, request.getProjectCode());

        Date now = new Date();
        QualityExecutionPO execution = findExecution(request);
        boolean supersededAttempt = false;
        if (execution != null) {
            supersededAttempt = isSupersededAttempt(execution, request, taskInstance);
            String identityError = validateExecutionIdentity(
                    execution, request, taskInstance, monitorId, supersededAttempt);
            if (identityError != null) {
                return rejected(request, identityError);
            }
            boolean triggerFailedPrecreated =
                    execution.getExecutionStatus() == DataQualityExecutionStatus.FAILED
                            && execution.getTaskInstanceId() == null;
            boolean supersededRevive = supersededAttempt
                    && execution.getExecutionStatus() != DataQualityExecutionStatus.SUCCESS;
            if (isTerminal(execution.getExecutionStatus()) && !triggerFailedPrecreated && !supersededRevive) {
                return DataQualityReportAck.accepted(DataQualityReportType.FINAL.matches(request.getReportType())
                        ? "FINAL_ALREADY_ACCEPTED"
                        : "DUPLICATE");
            }
            if (supersededAttempt) {
                execution.setTaskInstanceId(request.getTaskInstanceId());
            }
        } else {
            execution = newExecution(request, taskInstance, monitor, params, monitorId, now);
        }

        boolean finalReport = DataQualityReportType.FINAL.matches(request.getReportType());
        if (!finalReport) {
            return acceptStart(execution, request, taskInstance, now, monitor, supersededAttempt);
        }
        return acceptFinal(execution, request, taskInstance, monitor, now);
    }

    private DataQualityReportAck acceptStart(QualityExecutionPO execution, DataQualityReportRequest request,
                                             TaskInstance taskInstance, Date now, QualityMonitorPO monitor,
                                             boolean supersededAttempt) {
        if (execution.getId() != null && execution.getTaskInstanceId() != null && !supersededAttempt
                && !Objects.equals(execution.getTaskInstanceId(), request.getTaskInstanceId())) {
            return rejected(request, "Execution identity cannot be changed");
        }
        if (execution.getId() != null && DataQualityExecutionStatus.RUNNING == execution.getExecutionStatus()
                && Objects.equals(execution.getTaskInstanceId(), request.getTaskInstanceId())
                && !supersededAttempt) {
            return DataQualityReportAck.accepted("DUPLICATE");
        }
        Date startedAt = request.getStartedAt() == null ? now : new Date(request.getStartedAt());
        attachExecutionIdentity(execution, request, taskInstance);
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setStartedAt(startedAt);
        execution.setErrorMessage(null);
        execution.setUpdateTime(now);
        saveExecution(execution);
        return DataQualityReportAck.accepted("ACCEPTED");
    }

    private DataQualityReportAck acceptFinal(QualityExecutionPO execution, DataQualityReportRequest request,
                                             TaskInstance taskInstance, QualityMonitorPO monitor, Date now) {
        List<QualityRuleExecutionPO> ruleRows = buildRuleRows(request, execution, now);
        if (ruleRows == null) {
            return rejected(request, "Rule results contain invalid values");
        }
        int passed = 0;
        int failed = 0;
        int errors = 0;
        int notRun = 0;
        for (QualityRuleExecutionPO row : ruleRows) {
            switch (row.getCheckResult()) {
                case PASSED:
                    passed++;
                    break;
                case NOT_PASSED:
                    failed++;
                    break;
                case ERROR:
                    errors++;
                    break;
                case NOT_RUN:
                    notRun++;
                    break;
                default:
                    break;
            }
        }
        boolean canceled = Boolean.TRUE.equals(request.getCanceled());
        String workerError = trimToNull(request.getWorkerErrorMessage());
        DataQualityCheckResult result;
        DataQualityExecutionStatus status;
        String executionError = null;
        if (canceled) {
            result = DataQualityCheckResult.ERROR;
            status = DataQualityExecutionStatus.CANCELED;
            executionError = workerError != null ? workerError : "Quality execution canceled";
        } else if (workerError != null) {
            result = DataQualityCheckResult.ERROR;
            status = DataQualityExecutionStatus.FAILED;
            executionError = workerError;
        } else if (errors > 0) {
            result = DataQualityCheckResult.ERROR;
            status = DataQualityExecutionStatus.SUCCESS;
        } else if (failed > 0) {
            result = DataQualityCheckResult.NOT_PASSED;
            status = DataQualityExecutionStatus.SUCCESS;
        } else if (passed > 0) {
            result = DataQualityCheckResult.PASSED;
            status = DataQualityExecutionStatus.SUCCESS;
        } else {
            result = DataQualityCheckResult.ERROR;
            status = DataQualityExecutionStatus.FAILED;
            executionError = "No quality rule results were reported";
        }

        Date startedAt = execution.getStartedAt() != null ? execution.getStartedAt()
                : (request.getStartedAt() == null ? now : new Date(request.getStartedAt()));
        Date finishedAt = request.getFinishedAt() == null ? now : new Date(request.getFinishedAt());
        long durationMs = request.getDurationMs() != null
                ? Math.max(0L, request.getDurationMs())
                : Math.max(0L, finishedAt.getTime() - startedAt.getTime());

        attachExecutionIdentity(execution, request, taskInstance);
        execution.setExecutionStatus(status);
        execution.setCheckResult(result);
        execution.setTotalRules(ruleRows.size());
        execution.setPassedRules(passed);
        execution.setFailedRules(failed);
        execution.setErrorRules(errors);
        execution.setNotRunRules(notRun);
        execution.setStartedAt(startedAt);
        execution.setFinishedAt(finishedAt);
        execution.setDurationMs(durationMs);
        execution.setErrorMessage(truncate(executionError, 1000));
        execution.setUpdateTime(now);
        saveExecution(execution);
        for (QualityRuleExecutionPO row : ruleRows) {
            row.setExecutionId(execution.getId());
        }

        qualityRuleExecutionDao.deleteByExecutionId(execution.getId());
        if (!ruleRows.isEmpty()) {
            qualityRuleExecutionDao.insertBatch(ruleRows);
        }
        if (monitor != null) {
            qualityMonitorDao.updateLastResult(
                    monitor.getId(), execution.getProjectCode(), execution.getExecutionNo(),
                    result, finishedAt, now);
        }
        log.info("Accepted DATA_QUALITY final report, executionNo={}, projectCode={}, result={}, status={}, "
                + "passed={}, failed={}, error={}, notRun={}",
                execution.getExecutionNo(), execution.getProjectCode(), result, status,
                passed, failed, errors, notRun);
        return DataQualityReportAck.accepted("ACCEPTED");
    }

    private List<QualityRuleExecutionPO> buildRuleRows(DataQualityReportRequest request,
                                                       QualityExecutionPO execution, Date now) {
        List<DataQualityRuleResultReport> reports = request.getRules();
        if (reports == null) {
            return new ArrayList<>();
        }
        if (reports.size() > MAX_RULE_RESULTS) {
            return null;
        }
        List<QualityRuleExecutionPO> rows = new ArrayList<>(reports.size());
        for (DataQualityRuleResultReport report : reports) {
            if (report == null) {
                return null;
            }
            DataQualityCheckResult checkResult = DataQualityCheckResult.fromCode(report.getCheckResult());
            if (checkResult == null || checkResult == DataQualityCheckResult.RUNNING) {
                return null;
            }
            QualityRuleExecutionPO row = new QualityRuleExecutionPO();
            row.setExecutionId(execution.getId());
            row.setRuleId(report.getRuleId());
            row.setRuleName(truncate(defaultString(report.getRuleName(), "rule"), 100));
            row.setTemplateCode(truncate(report.getTemplateCode(), 64));
            row.setRuleType(report.getRuleType() == null ? null
                    : io.yak.ops.common.enums.DataQualityRuleType.fromCode(report.getRuleType()));
            row.setColumnName(truncate(report.getColumnName(), 256));
            row.setCheckResult(checkResult);
            row.setMetricValue(truncate(report.getMetricValue(), 256));
            row.setExpectedValue(truncate(report.getExpectedValue(), 500));
            row.setExecutedSql(truncate(report.getExecutedSql(), 65535));
            row.setErrorMessage(truncate(report.getErrorMessage(), 1000));
            row.setDurationMs(report.getDurationMs() == null ? 0L : Math.max(0L, report.getDurationMs()));
            row.setCreateTime(now);
            rows.add(row);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void finalizeUnreported(int taskInstanceId, String reason) {
        if (taskInstanceId <= 0) {
            return;
        }
        TaskInstance taskInstance = taskInstanceDao.queryByIdForUpdate(taskInstanceId);
        if (taskInstance == null || !TASK_TYPE.equals(taskInstance.getTaskType())
                || taskInstance.getProjectCode() == null
                || taskInstance.getState() == TaskExecutionStatus.SUCCESS) {
            return;
        }
        long projectCode = taskInstance.getProjectCode();
        JsonNode params = parseTaskParams(taskInstance.getTaskParams());
        Long monitorId = jsonLong(params, "monitorId");
        QualityExecutionPO execution = qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(
                taskInstanceId, projectCode);
        QualityMonitorPO monitor = monitorId == null ? null
                : qualityMonitorDao.queryByIdAndProjectCode(monitorId, projectCode);
        if (execution == null && monitor != null && monitor.getTaskCode() == taskInstance.getTaskCode()) {
            if (taskInstance.getWorkflowInstanceId() > 0) {
                execution = qualityExecutionDao.queryActiveByWorkflowInstanceIdAndProjectCode(
                        taskInstance.getWorkflowInstanceId(), projectCode, taskInstanceId);
            }
            if (execution == null) {
                execution = qualityExecutionDao.queryLatestUnlinkedActiveByMonitorIdAndProjectCode(
                        monitor.getId(), projectCode);
            }
        }
        String message = truncate(defaultString(reason, "Task ended before reporting quality results"), 1000);
        Date now = new Date();
        if (execution == null) {
            execution = createUnreportedExecution(taskInstance, monitor, params, monitorId, projectCode, now, message);
            if (execution == null) {
                log.warn("Could not create unreported quality execution for taskInstanceId={}", taskInstanceId);
                return;
            }
        } else {
            boolean triggerFailedPrecreated =
                    execution.getExecutionStatus() == DataQualityExecutionStatus.FAILED
                            && execution.getTaskInstanceId() == null;
            if ((isTerminal(execution.getExecutionStatus()) && !triggerFailedPrecreated)
                    || execution.getExecutionStatus() == DataQualityExecutionStatus.CANCELED) {
                return;
            }
            Date startedAt = execution.getStartedAt() != null ? execution.getStartedAt()
                    : (taskInstance.getStartTime() != null ? taskInstance.getStartTime() : now);
            execution.setTaskInstanceId(taskInstance.getId());
            if (execution.getWorkflowInstanceId() == null && taskInstance.getWorkflowInstanceId() > 0) {
                execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId());
            }
            execution.setExecutionStatus(DataQualityExecutionStatus.FAILED);
            execution.setCheckResult(DataQualityCheckResult.ERROR);
            execution.setStartedAt(startedAt);
            execution.setFinishedAt(now);
            execution.setDurationMs(Math.max(0L, now.getTime() - startedAt.getTime()));
            execution.setErrorMessage(message);
            execution.setUpdateTime(now);
            saveExecution(execution);
        }
        QualityMonitorPO projectionMonitor = monitor != null ? monitor
                : (execution.getMonitorId() == null ? null
                        : qualityMonitorDao.queryByIdAndProjectCode(execution.getMonitorId(), projectCode));
        if (projectionMonitor != null) {
            qualityMonitorDao.updateLastResult(
                    projectionMonitor.getId(), projectCode, execution.getExecutionNo(),
                    DataQualityCheckResult.ERROR, now, now);
        }
        log.warn("Finalized unreported DATA_QUALITY execution, taskInstanceId={}, executionNo={}, reason={}",
                taskInstanceId, execution.getExecutionNo(), message);
    }

    private QualityExecutionPO createUnreportedExecution(TaskInstance taskInstance, QualityMonitorPO monitor,
                                                         JsonNode params, Long monitorId, long projectCode,
                                                         Date now, String message) {
        String tableName = firstNonBlank(monitor == null ? null : monitor.getTableName(), jsonText(params, "table"));
        Integer datasourceId = monitor == null ? jsonInteger(params, "datasource")
                : monitor.getDatasourceId();
        if (monitorId == null || datasourceId == null || datasourceId <= 0 || tableName == null) {
            return null;
        }
        String executionNo = truncate("dq-task-" + taskInstance.getId(), 64);
        QualityExecutionPO existing = qualityExecutionDao.queryByExecutionNoAndProjectCode(executionNo, projectCode);
        if (existing != null) {
            return existing;
        }
        Date startedAt = taskInstance.getStartTime() != null ? taskInstance.getStartTime() : now;
        Date queuedAt = taskInstance.getFirstSubmitTime() != null ? taskInstance.getFirstSubmitTime() : startedAt;
        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setProjectCode(projectCode);
        execution.setExecutionNo(executionNo);
        execution.setMonitorId(monitorId);
        execution.setMonitorName(truncate(firstNonBlank(monitor == null ? null : monitor.getMonitorName(),
                jsonText(params, "monitorName"), taskInstance.getName()), 100));
        execution.setDimensionTableId(firstNonBlank(monitor == null ? null : monitor.getDimensionTableId(),
                jsonText(params, "dimensionTableId")));
        execution.setPublishId(firstNonBlank(monitor == null ? null : monitor.getPublishId(),
                jsonText(params, "publishId")));
        execution.setDatasourceId(datasourceId);
        execution.setDatasourceName(firstNonBlank(monitor == null ? null : monitor.getDatasourceName(),
                jsonText(params, "datasourceName")));
        execution.setDatabaseName(firstNonBlank(monitor == null ? null : monitor.getDatabaseName(),
                jsonText(params, "database")));
        execution.setTableName(truncate(tableName, 256));
        execution.setTriggerType(resolveTriggerType(taskInstance));
        execution.setTaskInstanceId(taskInstance.getId());
        execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId() > 0
                ? taskInstance.getWorkflowInstanceId()
                : null);
        execution.setExecutionStatus(DataQualityExecutionStatus.FAILED);
        execution.setCheckResult(DataQualityCheckResult.ERROR);
        execution.setTotalRules(0);
        execution.setPassedRules(0);
        execution.setFailedRules(0);
        execution.setErrorRules(0);
        execution.setNotRunRules(0);
        execution.setOperatorName(truncate(firstNonBlank(monitor == null ? null : monitor.getOwner(),
                jsonText(params, "owner"), "workflow"), 128));
        execution.setQueuedAt(queuedAt);
        execution.setStartedAt(startedAt);
        execution.setFinishedAt(now);
        execution.setDurationMs(Math.max(0L, now.getTime() - startedAt.getTime()));
        execution.setErrorMessage(message);
        execution.setCreateTime(now);
        execution.setUpdateTime(now);
        qualityExecutionDao.insert(execution);
        return execution;
    }

    private DataQualityTriggerType resolveTriggerType(TaskInstance taskInstance) {
        if (taskInstance.getWorkflowInstanceId() > 0) {
            WorkflowInstance workflow = workflowInstanceDao.queryById(taskInstance.getWorkflowInstanceId());
            if (workflow != null && workflow.getScheduleTime() != null) {
                return DataQualityTriggerType.SCHEDULE;
            }
        }
        return DataQualityTriggerType.WORKFLOW;
    }

    private QualityExecutionPO newExecution(DataQualityReportRequest request, TaskInstance taskInstance,
                                            QualityMonitorPO monitor, JsonNode params, Long monitorId, Date now) {
        String executionNo = trimToNull(request.getExecutionNo());
        if (executionNo == null) {
            executionNo = "dq-task-" + request.getTaskInstanceId();
        }
        String tableName = firstNonBlank(request.getTableName(),
                monitor == null ? null : monitor.getTableName(), jsonText(params, "table"));
        Integer datasourceId = request.getDatasourceId() != null ? request.getDatasourceId()
                : (monitor == null ? jsonInteger(params, "datasource") : monitor.getDatasourceId());
        Date queuedAt = request.getStartedAt() == null ? now : new Date(request.getStartedAt());
        if (taskInstance.getFirstSubmitTime() != null) {
            queuedAt = taskInstance.getFirstSubmitTime();
        }
        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setProjectCode(request.getProjectCode());
        execution.setExecutionNo(executionNo);
        execution.setMonitorId(monitorId);
        execution.setMonitorName(truncate(firstNonBlank(request.getMonitorName(),
                monitor == null ? null : monitor.getMonitorName(),
                jsonText(params, "monitorName"), taskInstance.getName()), 100));
        execution.setDimensionTableId(firstNonBlank(request.getDimensionTableId(),
                monitor == null ? null : monitor.getDimensionTableId(),
                jsonText(params, "dimensionTableId")));
        execution.setPublishId(firstNonBlank(request.getPublishId(),
                monitor == null ? null : monitor.getPublishId(),
                jsonText(params, "publishId")));
        execution.setDatasourceId(datasourceId);
        execution.setDatasourceName(firstNonBlank(request.getDatasourceName(),
                monitor == null ? null : monitor.getDatasourceName(),
                jsonText(params, "datasourceName")));
        execution.setDatabaseName(firstNonBlank(request.getDatabaseName(),
                monitor == null ? null : monitor.getDatabaseName(),
                jsonText(params, "database")));
        execution.setTableName(truncate(tableName, 256));
        boolean scheduled = request.getScheduleTime() != null && request.getScheduleTime() > 0L;
        execution.setTriggerType(scheduled ? DataQualityTriggerType.SCHEDULE : DataQualityTriggerType.WORKFLOW);
        execution.setTaskInstanceId(request.getTaskInstanceId());
        execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId() > 0
                ? taskInstance.getWorkflowInstanceId()
                : request.getWorkflowInstanceId());
        execution.setExecutionStatus(DataQualityExecutionStatus.WAITING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setTotalRules(0);
        execution.setPassedRules(0);
        execution.setFailedRules(0);
        execution.setErrorRules(0);
        execution.setNotRunRules(0);
        execution.setOperatorName(truncate(firstNonBlank(request.getOperatorName(),
                monitor == null ? null : monitor.getOwner(), jsonText(params, "owner"), "workflow"), 128));
        execution.setQueuedAt(queuedAt);
        execution.setCreateTime(now);
        execution.setUpdateTime(now);
        return execution;
    }

    private QualityExecutionPO findExecution(DataQualityReportRequest request) {
        QualityExecutionPO execution = null;
        if (StringUtils.isNotBlank(request.getExecutionNo())) {
            execution = qualityExecutionDao.queryByExecutionNoAndProjectCode(
                    request.getExecutionNo().trim(), request.getProjectCode());
        }
        if (execution == null) {
            execution = qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(
                    request.getTaskInstanceId(), request.getProjectCode());
        }
        if (execution == null && StringUtils.isBlank(request.getExecutionNo())) {
            execution = qualityExecutionDao.queryByExecutionNoAndProjectCode(
                    "dq-task-" + request.getTaskInstanceId(), request.getProjectCode());
        }
        return execution;
    }

    private boolean isSupersededAttempt(QualityExecutionPO execution, DataQualityReportRequest request,
                                        TaskInstance currentTask) {
        if (execution == null || execution.getTaskInstanceId() == null
                || execution.getTaskInstanceId().equals(request.getTaskInstanceId())) {
            return false;
        }
        TaskInstance previous = taskInstanceDao.queryById(execution.getTaskInstanceId());
        if (previous == null || previous.getFlag() != Flag.NO
                || previous.getProjectCode() == null
                || !previous.getProjectCode().equals(currentTask.getProjectCode())
                || previous.getTaskCode() != currentTask.getTaskCode()
                || previous.getWorkflowInstanceId() != currentTask.getWorkflowInstanceId()) {
            return false;
        }
        return true;
    }

    private String validateExecutionIdentity(QualityExecutionPO execution, DataQualityReportRequest request,
                                             TaskInstance taskInstance, long resolvedMonitorId,
                                             boolean allowTaskInstanceChange) {
        if (execution.getMonitorId() == null || !execution.getMonitorId().equals(resolvedMonitorId)) {
            return "Execution monitor identity cannot be changed";
        }
        if (!allowTaskInstanceChange && execution.getTaskInstanceId() != null
                && !execution.getTaskInstanceId().equals(request.getTaskInstanceId())) {
            return "Execution task instance identity cannot be changed";
        }
        if (execution.getWorkflowInstanceId() != null && taskInstance.getWorkflowInstanceId() > 0
                && execution.getWorkflowInstanceId() != taskInstance.getWorkflowInstanceId()) {
            return "Execution workflow instance identity cannot be changed";
        }
        if (StringUtils.isNotBlank(request.getExecutionNo())
                && !request.getExecutionNo().trim().equals(execution.getExecutionNo())) {
            return "Execution number cannot be changed";
        }
        return null;
    }

    private void attachExecutionIdentity(QualityExecutionPO execution, DataQualityReportRequest request,
                                         TaskInstance taskInstance) {
        execution.setTaskInstanceId(request.getTaskInstanceId());
        if (execution.getWorkflowInstanceId() == null) {
            execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId() > 0
                    ? taskInstance.getWorkflowInstanceId()
                    : request.getWorkflowInstanceId());
        }
    }

    private void saveExecution(QualityExecutionPO execution) {
        if (execution.getId() == null) {
            qualityExecutionDao.insert(execution);
        } else if (!qualityExecutionDao.updateById(execution)) {
            throw new IllegalStateException("Quality execution was not persisted: " + execution.getExecutionNo());
        }
    }

    private static boolean isTerminal(DataQualityExecutionStatus status) {
        return status == DataQualityExecutionStatus.SUCCESS
                || status == DataQualityExecutionStatus.FAILED
                || status == DataQualityExecutionStatus.CANCELED;
    }

    private static String validateRequest(DataQualityReportRequest request) {
        if (request == null) {
            return "Report is required";
        }
        if (!Integer.valueOf(SUPPORTED_PROTOCOL_VERSION).equals(request.getProtocolVersion())) {
            return "Unsupported report protocol version";
        }
        if (request.getTaskInstanceId() == null || request.getTaskInstanceId() <= 0
                || request.getProjectCode() == null || request.getProjectCode() <= 0) {
            return "Task instance and project identity are required";
        }
        if (!DataQualityReportType.START.matches(request.getReportType())
                && !DataQualityReportType.FINAL.matches(request.getReportType())) {
            return "Unsupported report type";
        }
        if (request.getExecutionNo() != null && request.getExecutionNo().trim().length() > 64) {
            return "Execution number is too long";
        }
        if (request.getRules() != null && request.getRules().size() > MAX_RULE_RESULTS) {
            return "Too many rule results";
        }
        return null;
    }

    private static DataQualityReportAck rejected(DataQualityReportRequest request, String message) {
        log.warn("Rejected DATA_QUALITY report, taskInstanceId={}, reportType={}, reason={}",
                request == null ? null : request.getTaskInstanceId(),
                request == null ? null : request.getReportType(), message);
        return DataQualityReportAck.rejected(message);
    }

    private static JsonNode parseTaskParams(String taskParams) {
        try {
            return JSONUtils.parseObject(taskParams);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Long jsonLong(JsonNode node, String field) {
        if (node == null || !node.has(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            return Long.valueOf(value.asText().trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Integer jsonInteger(JsonNode node, String field) {
        Long value = jsonLong(node, field);
        if (value == null || value > Integer.MAX_VALUE || value < Integer.MIN_VALUE) {
            return null;
        }
        return value.intValue();
    }

    private static String jsonText(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        return trimToNull(node.get(field).asText());
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private static String defaultString(String value, String fallback) {
        return StringUtils.isBlank(value) ? fallback : value.trim();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

}
