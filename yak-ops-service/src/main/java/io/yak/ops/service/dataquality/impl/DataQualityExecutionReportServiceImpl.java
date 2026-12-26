package io.yak.ops.service.dataquality.impl;

import io.yak.ops.common.enums.AlertType;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityReportType;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.WarningType;
import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.AlertDao;
import io.yak.ops.dao.entity.Alert;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.repository.TaskInstanceDao;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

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
    private final AlertDao alertDao;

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
        QualityExecutionPO execution = qualityExecutionDao.queryByExecutionNoAndProjectCode(
                request.getExecutionNo().trim(), request.getProjectCode());
        if (execution == null) {
            return rejected(request, "Unknown quality execution");
        }
        if (request.getMonitorId() != null && execution.getMonitorId() != null
                && !execution.getMonitorId().equals(request.getMonitorId())) {
            return rejected(request, "Reported monitor does not match the execution");
        }
        if (execution.getWorkflowInstanceId() != null && taskInstance.getWorkflowInstanceId() > 0
                && execution.getWorkflowInstanceId() != taskInstance.getWorkflowInstanceId()) {
            return rejected(request, "Reported workflow instance does not match the execution");
        }
        boolean supersededAttempt = false;
        if (execution.getTaskInstanceId() != null
                && !execution.getTaskInstanceId().equals(request.getTaskInstanceId())) {
            if (!isSupersededAttempt(execution, taskInstance)) {
                return rejected(request, "Execution task instance identity cannot be changed");
            }
            supersededAttempt = true;
        }
        boolean triggerFailedPrecreated = execution.getExecutionStatus() == DataQualityExecutionStatus.FAILED
                && execution.getTaskInstanceId() == null;
        boolean supersededRevive = supersededAttempt
                && execution.getExecutionStatus() != DataQualityExecutionStatus.SUCCESS;
        if (isTerminal(execution.getExecutionStatus()) && !triggerFailedPrecreated && !supersededRevive) {
            return DataQualityReportAck.accepted(DataQualityReportType.FINAL.matches(request.getReportType())
                    ? "FINAL_ALREADY_ACCEPTED"
                    : "DUPLICATE");
        }
        Date now = new Date();
        if (!DataQualityReportType.FINAL.matches(request.getReportType())) {
            return acceptStart(execution, request, taskInstance, now, supersededAttempt);
        }
        return acceptFinal(execution, request, taskInstance, now);
    }

    private DataQualityReportAck acceptStart(QualityExecutionPO execution, DataQualityReportRequest request,
                                             TaskInstance taskInstance, Date now, boolean supersededAttempt) {
        if (DataQualityExecutionStatus.RUNNING == execution.getExecutionStatus()
                && Objects.equals(execution.getTaskInstanceId(), request.getTaskInstanceId())
                && !supersededAttempt) {
            return DataQualityReportAck.accepted("DUPLICATE");
        }
        Date startedAt = request.getStartedAt() == null ? now : new Date(request.getStartedAt());
        execution.setTaskInstanceId(request.getTaskInstanceId());
        if (execution.getWorkflowInstanceId() == null && taskInstance.getWorkflowInstanceId() > 0) {
            execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId());
        }
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setStartedAt(startedAt);
        execution.setErrorMessage(null);
        execution.setUpdateTime(now);
        saveExecution(execution);
        if (qualityRuleExecutionDao.queryByExecutionId(execution.getId()).isEmpty()) {
            Snapshot snapshot = parseSnapshot(execution.getTaskParamsSnapshot());
            if (snapshot != null && !snapshot.rules.isEmpty()) {
                List<QualityRuleExecutionPO> rows = new ArrayList<>(snapshot.rules.size());
                for (SnapshotRule rule : snapshot.rules) {
                    rows.add(placeholderRow(execution, rule, now));
                }
                qualityRuleExecutionDao.insertBatch(rows);
            }
        }
        return DataQualityReportAck.accepted("ACCEPTED");
    }

    private DataQualityReportAck acceptFinal(QualityExecutionPO execution, DataQualityReportRequest request,
                                             TaskInstance taskInstance, Date now) {
        Snapshot snapshot = parseSnapshot(execution.getTaskParamsSnapshot());
        if (snapshot == null) {
            return rejected(request, "Execution snapshot is invalid");
        }
        Map<Long, DataQualityRuleResultReport> reportedById = new LinkedHashMap<>();
        if (request.getRules() != null) {
            for (DataQualityRuleResultReport report : request.getRules()) {
                if (report == null || report.getRuleId() == null) {
                    return rejected(request, "Rule results contain invalid values");
                }
                if (reportedById.put(report.getRuleId(), report) != null) {
                    return rejected(request, "Rule results contain duplicate rule ids");
                }
            }
        }
        Set<Long> snapshotRuleIds = new HashSet<>();
        for (SnapshotRule rule : snapshot.rules) {
            snapshotRuleIds.add(rule.ruleId);
        }
        for (Long ruleId : reportedById.keySet()) {
            if (!snapshotRuleIds.contains(ruleId)) {
                return rejected(request, "Rule result does not belong to the execution snapshot");
            }
        }
        boolean canceled = Boolean.TRUE.equals(request.getCanceled());
        String workerError = trimToNull(request.getWorkerErrorMessage());
        List<QualityRuleExecutionPO> existingRows = qualityRuleExecutionDao.queryByExecutionId(execution.getId());
        Map<Long, QualityRuleExecutionPO> existingByRuleId = new LinkedHashMap<>();
        for (QualityRuleExecutionPO existing : existingRows) {
            if (existing.getRuleId() != null) {
                existingByRuleId.put(existing.getRuleId(), existing);
            }
        }
        List<QualityRuleExecutionPO> rows = new ArrayList<>(snapshot.rules.size());
        int passed = 0;
        int orange = 0;
        int red = 0;
        int checkFailed = 0;
        int notRun = 0;
        boolean anyBlock = false;
        boolean anyAlert = false;
        for (SnapshotRule rule : snapshot.rules) {
            DataQualityRuleResultReport report = reportedById.get(rule.ruleId);
            DataQualityCheckResult checkResult;
            if (report == null) {
                checkResult = workerError != null || canceled
                        ? DataQualityCheckResult.CHECK_FAILED
                        : DataQualityCheckResult.NOT_RUN;
            } else {
                checkResult = DataQualityCheckResult.fromCode(report.getCheckResult());
                if (checkResult == null || checkResult == DataQualityCheckResult.RUNNING) {
                    return rejected(request, "Rule results contain invalid values");
                }
            }
            DataQualityIssueDisposition disposition = disposition(snapshot, rule, checkResult);
            anyBlock = anyBlock || disposition.hasBlock();
            anyAlert = anyAlert || disposition.hasAlert();
            switch (checkResult) {
                case PASSED:
                    passed++;
                    break;
                case ORANGE:
                    orange++;
                    break;
                case RED:
                    red++;
                    break;
                case CHECK_FAILED:
                    checkFailed++;
                    break;
                case NOT_RUN:
                    notRun++;
                    break;
                default:
                    break;
            }
            QualityRuleExecutionPO row = buildFinalRow(execution, rule, report, checkResult, disposition, now);
            QualityRuleExecutionPO existing = existingByRuleId.get(rule.ruleId);
            if (existing != null) {
                row.setId(existing.getId());
                row.setCreateTime(existing.getCreateTime());
                row.setHandleStatus(mergeHandleStatus(existing.getHandleStatus(), checkResult));
            } else {
                row.setHandleStatus(DataQualityHandleStatus.fromCheckResult(checkResult));
            }
            if (workerError != null && report == null) {
                row.setErrorMessage(truncate(workerError, 1000));
            } else if (canceled && report == null) {
                row.setErrorMessage("任务已取消");
            } else if (report == null) {
                row.setErrorMessage("Worker 未上报该规则结果");
            }
            rows.add(row);
        }
        DataQualityCheckResult overallResult;
        DataQualityExecutionStatus status;
        String executionError = null;
        if (canceled) {
            overallResult = DataQualityCheckResult.CHECK_FAILED;
            status = DataQualityExecutionStatus.CANCELED;
            executionError = workerError != null ? workerError : "Quality execution canceled";
        } else if (workerError != null) {
            overallResult = DataQualityCheckResult.CHECK_FAILED;
            status = DataQualityExecutionStatus.FAILED;
            executionError = workerError;
        } else {
            status = DataQualityExecutionStatus.SUCCESS;
            if (checkFailed > 0) {
                overallResult = DataQualityCheckResult.CHECK_FAILED;
            } else if (red > 0) {
                overallResult = DataQualityCheckResult.RED;
            } else if (orange > 0) {
                overallResult = DataQualityCheckResult.ORANGE;
            } else if (passed > 0) {
                overallResult = DataQualityCheckResult.PASSED;
            } else if (notRun > 0) {
                overallResult = DataQualityCheckResult.NOT_RUN;
            } else {
                overallResult = DataQualityCheckResult.CHECK_FAILED;
                executionError = "No quality rule results were reported";
            }
        }
        DataQualityIssueDisposition overallDisposition = DataQualityIssueDisposition.NONE
                .combine(anyBlock, anyAlert);
        Date startedAt = execution.getStartedAt() != null ? execution.getStartedAt()
                : (request.getStartedAt() == null ? now : new Date(request.getStartedAt()));
        Date finishedAt = request.getFinishedAt() == null ? now : new Date(request.getFinishedAt());
        long durationMs = request.getDurationMs() != null
                ? Math.max(0L, request.getDurationMs())
                : Math.max(0L, finishedAt.getTime() - startedAt.getTime());

        execution.setTaskInstanceId(request.getTaskInstanceId());
        if (execution.getWorkflowInstanceId() == null && taskInstance.getWorkflowInstanceId() > 0) {
            execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId());
        }
        execution.setExecutionStatus(status);
        execution.setCheckResult(overallResult);
        execution.setTotalRules(rows.size());
        execution.setPassedRules(passed);
        execution.setOrangeRules(orange);
        execution.setRedRules(red);
        execution.setCheckFailedRules(checkFailed);
        execution.setNotRunRules(notRun);
        execution.setIssueDisposition(overallDisposition);
        execution.setStartedAt(startedAt);
        execution.setFinishedAt(finishedAt);
        execution.setDurationMs(durationMs);
        execution.setErrorMessage(truncate(executionError, 1000));
        execution.setUpdateTime(now);
        saveExecution(execution);
        List<QualityRuleExecutionPO> newRows = new ArrayList<>();
        for (QualityRuleExecutionPO row : rows) {
            row.setProjectCode(execution.getProjectCode());
            row.setExecutionId(execution.getId());
            if (row.getId() != null) {
                if (!qualityRuleExecutionDao.updateById(row)) {
                    throw new IllegalStateException("Quality rule execution was not persisted: " + row.getId());
                }
            } else {
                newRows.add(row);
            }
        }
        if (!newRows.isEmpty()) {
            qualityRuleExecutionDao.insertBatch(newRows);
        }
        for (QualityRuleExecutionPO existing : existingRows) {
            if (existing.getRuleId() == null || !snapshotRuleIds.contains(existing.getRuleId())) {
                qualityRuleExecutionDao.deleteById(existing.getId());
            }
        }
        if (execution.getMonitorId() != null) {
            qualityMonitorDao.updateLastResult(execution.getMonitorId(), execution.getProjectCode(),
                    execution.getExecutionNo(), overallResult, finishedAt, now);
        }
        if (overallDisposition.hasAlert()) {
            sendQualityAlert(execution, rows, finishedAt);
        }
        log.info("Accepted DATA_QUALITY final report, executionNo={}, projectCode={}, result={}, status={}, "
                + "passed={}, orange={}, red={}, checkFailed={}, notRun={}, disposition={}",
                execution.getExecutionNo(), execution.getProjectCode(), overallResult, status,
                passed, orange, red, checkFailed, notRun, overallDisposition);
        return DataQualityReportAck.accepted("ACCEPTED");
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
        QualityExecutionPO execution = qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(
                taskInstanceId, projectCode);
        if (execution == null && taskInstance.getWorkflowInstanceId() > 0) {
            execution = qualityExecutionDao.queryActiveByWorkflowInstanceIdAndProjectCode(
                    taskInstance.getWorkflowInstanceId(), projectCode);
        }
        if (execution == null || isTerminal(execution.getExecutionStatus())) {
            return;
        }
        String message = truncate(StringUtils.isBlank(reason) ? "Task ended before reporting quality results"
                : reason.trim(), 1000);
        Date now = new Date();
        Date startedAt = execution.getStartedAt() != null ? execution.getStartedAt()
                : (taskInstance.getStartTime() != null ? taskInstance.getStartTime() : now);
        execution.setTaskInstanceId(taskInstanceId);
        if (execution.getWorkflowInstanceId() == null && taskInstance.getWorkflowInstanceId() > 0) {
            execution.setWorkflowInstanceId(taskInstance.getWorkflowInstanceId());
        }
        execution.setExecutionStatus(DataQualityExecutionStatus.FAILED);
        execution.setCheckResult(DataQualityCheckResult.CHECK_FAILED);
        execution.setStartedAt(startedAt);
        execution.setFinishedAt(now);
        execution.setDurationMs(Math.max(0L, now.getTime() - startedAt.getTime()));
        execution.setErrorMessage(message);
        execution.setIssueDisposition(DataQualityIssueDisposition.NONE);
        List<QualityRuleExecutionPO> rows = qualityRuleExecutionDao.queryByExecutionId(execution.getId());
        int checkFailed = 0;
        for (QualityRuleExecutionPO row : rows) {
            if (row.getCheckResult() == DataQualityCheckResult.RUNNING
                    || row.getCheckResult() == DataQualityCheckResult.NOT_RUN) {
                row.setCheckResult(DataQualityCheckResult.CHECK_FAILED);
                row.setIssueDisposition(DataQualityIssueDisposition.NONE);
                if (row.getHandleStatus() == null || row.getHandleStatus() == DataQualityHandleStatus.NONE) {
                    row.setHandleStatus(DataQualityHandleStatus.UNHANDLED);
                }
                row.setErrorMessage(message);
                row.setFinishedAt(now);
                row.setDurationMs(0L);
                row.setUpdateTime(now);
                qualityRuleExecutionDao.updateById(row);
            }
            if (row.getCheckResult() == DataQualityCheckResult.CHECK_FAILED) {
                checkFailed++;
            }
        }
        if (rows.isEmpty()) {
            int total = execution.getTotalRules() == null ? 0 : execution.getTotalRules();
            checkFailed = total;
            execution.setTotalRules(total);
        } else {
            execution.setTotalRules(rows.size());
        }
        execution.setPassedRules(0);
        execution.setOrangeRules(0);
        execution.setRedRules(0);
        execution.setCheckFailedRules(checkFailed);
        execution.setNotRunRules(0);
        execution.setUpdateTime(now);
        saveExecution(execution);
        if (execution.getMonitorId() != null) {
            qualityMonitorDao.updateLastResult(execution.getMonitorId(), projectCode,
                    execution.getExecutionNo(), DataQualityCheckResult.CHECK_FAILED, now, now);
        }
        log.warn("Finalized unreported DATA_QUALITY execution, taskInstanceId={}, executionNo={}, reason={}",
                taskInstanceId, execution.getExecutionNo(), message);
    }

    private QualityRuleExecutionPO buildFinalRow(QualityExecutionPO execution, SnapshotRule rule,
                                                 DataQualityRuleResultReport report,
                                                 DataQualityCheckResult checkResult,
                                                 DataQualityIssueDisposition disposition, Date now) {
        QualityRuleExecutionPO row = baseRuleRow(execution, rule, now);
        row.setCheckResult(checkResult);
        row.setIssueDisposition(disposition);
        if (report != null) {
            row.setMetricValue(truncate(report.getMetricValue(), 256));
            row.setRawMetricValue(truncate(report.getRawMetricValue(), 256));
            if (report.getBaselineValue() != null) {
                row.setBaselineValue(truncate(report.getBaselineValue(), 256));
            }
            if (report.getBaselineDate() != null) {
                row.setBaselineDate(parseBaselineDate(report.getBaselineDate()));
            }
            if (report.getBaselineMissing() != null) {
                row.setBaselineMissing(report.getBaselineMissing());
            }
            row.setCompareMetricValue(truncate(report.getCompareMetricValue(), 256));
            row.setCompareSql(truncate(report.getCompareSql(), 65535));
            row.setResultMessage(truncate(trimToNull(report.getResultMessage()), 1000));
            row.setExecutedSql(truncate(report.getExecutedSql(), 65535));
            row.setErrorMessage(truncate(trimToNull(report.getErrorMessage()), 1000));
            row.setDurationMs(report.getDurationMs() == null ? 0L : Math.max(0L, report.getDurationMs()));
            row.setStartedAt(report.getStartedAt() == null ? null : new Date(report.getStartedAt()));
            row.setFinishedAt(report.getFinishedAt() == null ? null : new Date(report.getFinishedAt()));
        } else {
            row.setDurationMs(0L);
        }
        row.setUpdateTime(now);
        return row;
    }

    private QualityRuleExecutionPO placeholderRow(QualityExecutionPO execution, SnapshotRule rule, Date now) {
        QualityRuleExecutionPO row = baseRuleRow(execution, rule, now);
        row.setExecutionId(execution.getId());
        row.setProjectCode(execution.getProjectCode());
        row.setCheckResult(DataQualityCheckResult.RUNNING);
        row.setIssueDisposition(DataQualityIssueDisposition.NONE);
        row.setHandleStatus(DataQualityHandleStatus.NONE);
        row.setCreateTime(now);
        row.setUpdateTime(now);
        return row;
    }

    private static DataQualityHandleStatus mergeHandleStatus(DataQualityHandleStatus existing,
                                                             DataQualityCheckResult checkResult) {
        if (existing == DataQualityHandleStatus.HANDLED || existing == DataQualityHandleStatus.UNHANDLED) {
            return existing;
        }
        return DataQualityHandleStatus.fromCheckResult(checkResult);
    }

    private QualityRuleExecutionPO baseRuleRow(QualityExecutionPO execution, SnapshotRule rule, Date now) {
        QualityRuleExecutionPO row = new QualityRuleExecutionPO();
        row.setProjectCode(execution.getProjectCode());
        row.setExecutionId(execution.getId());
        row.setRuleId(rule.ruleId);
        row.setRuleName(truncate(rule.ruleName, 200));
        row.setTemplateCode(truncate(rule.templateCode, 64));
        row.setTemplateName(truncate(rule.templateName, 100));
        row.setRuleScope(rule.ruleScope);
        row.setQualityDimension(rule.qualityDimension);
        row.setSeverity(rule.severity);
        row.setFieldName(truncate(rule.fieldName, 256));
        row.setOwnerName(truncate(rule.owner, 128));
        row.setThresholdsJson(rule.thresholdsJson);
        row.setThresholdSummary(truncate(rule.thresholdSummary, 500));
        row.setHandleStatus(DataQualityHandleStatus.NONE);
        row.setBaselineValue(truncate(rule.baselineValue, 256));
        row.setBaselineDate(parseBaselineDate(rule.baselineDate));
        row.setBaselineMissing(Boolean.TRUE.equals(rule.baselineMissing));
        row.setCreateTime(now);
        return row;
    }

    private static Date parseBaselineDate(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        try {
            return java.sql.Date.valueOf(value.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private DataQualityIssueDisposition disposition(Snapshot snapshot, SnapshotRule rule,
                                                    DataQualityCheckResult result) {
        if (rule.severity == null || !result.isProblem()) {
            return DataQualityIssueDisposition.NONE;
        }
        String combo = rule.severity.name() + ":" + result.name();
        boolean block = snapshot.blockPolicy.contains(combo);
        boolean alert = snapshot.alertPolicy.contains(combo);
        return DataQualityIssueDisposition.NONE.combine(block, alert);
    }

    private void sendQualityAlert(QualityExecutionPO execution, List<QualityRuleExecutionPO> rows,
                                  Date finishedAt) {
        Integer alertGroupId = execution.getAlertGroupId();
        if (alertGroupId == null || alertGroupId <= 0) {
            return;
        }
        List<Map<String, Object>> contentRows = new ArrayList<>();
        for (QualityRuleExecutionPO row : rows) {
            if (row.getIssueDisposition() == null || !row.getIssueDisposition().hasAlert()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("监控名称", execution.getMonitorName());
            item.put("表名", execution.getTableName());
            item.put("规则名称", row.getRuleName());
            item.put("重要程度", severityLabel(row.getSeverity()));
            item.put("校验结果", checkResultLabel(row.getCheckResult()));
            item.put("指标值", row.getMetricValue());
            item.put("结果说明", StringUtils.defaultIfBlank(row.getResultMessage(),
                    StringUtils.defaultIfBlank(row.getErrorMessage(), "-")));
            item.put("触发方式", triggerLabel(execution.getTriggerType()));
            item.put("结束时间", finishedAt);
            contentRows.add(item);
        }
        if (contentRows.isEmpty()) {
            return;
        }
        Alert alert = new Alert();
        alert.setTitle("数据质量告警 - " + execution.getMonitorName());
        alert.setContent(JSONUtils.toJsonString(contentRows));
        alert.setWarningType(WarningType.FAILURE);
        alert.setAlertGroupId(alertGroupId);
        alert.setAlertType(AlertType.DATA_QUALITY_ALERT);
        alert.setProjectCode(execution.getProjectCode());
        alert.setWorkflowInstanceId(execution.getWorkflowInstanceId());
        alert.setCreateTime(finishedAt);
        alert.setUpdateTime(finishedAt);
        try {
            alertDao.addAlert(alert);
        } catch (RuntimeException exception) {
            log.warn("Could not enqueue quality alert, executionNo={}", execution.getExecutionNo(), exception);
        }
    }

    private Snapshot parseSnapshot(String json) {
        if (StringUtils.isBlank(json)) {
            return null;
        }
        try {
            ObjectNode root = JSONUtils.parseObject(json);
            if (root == null) {
                return null;
            }
            Snapshot snapshot = new Snapshot();
            JsonNode rulesNode = root.get("rules");
            if (rulesNode != null && rulesNode.isArray()) {
                for (JsonNode node : rulesNode) {
                    if (node == null || !node.isObject() || Boolean.FALSE.equals(booleanValue(node, "enabled"))) {
                        continue;
                    }
                    SnapshotRule rule = new SnapshotRule();
                    rule.ruleId = longValue(node, "ruleId");
                    if (rule.ruleId == null || rule.ruleId <= 0) {
                        continue;
                    }
                    rule.ruleName = textValue(node, "ruleName");
                    rule.templateCode = textValue(node, "templateCode");
                    rule.templateName = textValue(node, "templateName");
                    rule.ruleScope = DataQualityRuleScope.fromCode(textValue(node, "ruleScope"));
                    rule.qualityDimension = DataQualityQualityDimension.fromCode(
                            textValue(node, "qualityDimension"));
                    rule.severity = DataQualitySeverity.fromCode(textValue(node, "severity"));
                    rule.fieldName = textValue(node, "fieldName");
                    rule.owner = textValue(node, "owner");
                    JsonNode thresholds = node.get("thresholds");
                    rule.thresholdsJson = thresholds == null ? null : JSONUtils.toJsonString(thresholds);
                    rule.thresholdSummary = textValue(node, "thresholdSummary");
                    rule.baselineValue = textValue(node, "baselineValue");
                    rule.baselineDate = textValue(node, "baselineDate");
                    rule.baselineMissing = booleanValue(node, "baselineMissing");
                    snapshot.rules.add(rule);
                }
            }
            snapshot.blockPolicy.addAll(stringList(root.get("blockPolicy")));
            snapshot.alertPolicy.addAll(stringList(root.get("alertPolicy")));
            return snapshot;
        } catch (RuntimeException exception) {
            log.warn("Could not parse quality execution snapshot", exception);
            return null;
        }
    }

    private List<String> stringList(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                if (item != null && item.isTextual()) {
                    result.add(item.asText());
                }
            }
        }
        return result;
    }

    private boolean isSupersededAttempt(QualityExecutionPO execution, TaskInstance currentTask) {
        if (execution.getTaskInstanceId() == null) {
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
        if (StringUtils.isBlank(request.getExecutionNo()) || request.getExecutionNo().trim().length() > 64) {
            return "Execution number is required and must not exceed 64 characters";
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

    private static Long longValue(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            return Long.valueOf(value.asText().trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Boolean booleanValue(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        return value.isBoolean() ? value.asBoolean() : Boolean.valueOf(value.asText());
    }

    private static String textValue(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        return trimToNull(node.get(field).asText());
    }

    private static String severityLabel(DataQualitySeverity severity) {
        if (severity == DataQualitySeverity.STRONG) {
            return "强规则";
        }
        if (severity == DataQualitySeverity.WEAK) {
            return "弱规则";
        }
        return "-";
    }

    private static String checkResultLabel(DataQualityCheckResult result) {
        if (result == null) {
            return "-";
        }
        switch (result) {
            case PASSED:
                return "通过";
            case ORANGE:
                return "橙色异常";
            case RED:
                return "红色异常";
            case CHECK_FAILED:
                return "校验失败";
            case NOT_RUN:
                return "未运行";
            default:
                return "校验中";
        }
    }

    private static String triggerLabel(DataQualityTriggerType triggerType) {
        if (triggerType == DataQualityTriggerType.WORKFLOW_TASK) {
            return "工作流节点";
        }
        return "手动触发";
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

    private static final class Snapshot {

        private final List<SnapshotRule> rules = new ArrayList<>();
        private final Set<String> blockPolicy = new HashSet<>();
        private final Set<String> alertPolicy = new HashSet<>();
    }

    private static final class SnapshotRule {

        private Long ruleId;
        private String ruleName;
        private String templateCode;
        private String templateName;
        private DataQualityRuleScope ruleScope;
        private DataQualityQualityDimension qualityDimension;
        private DataQualitySeverity severity;
        private String fieldName;
        private String owner;
        private String thresholdsJson;
        private String thresholdSummary;
        private String baselineValue;
        private String baselineDate;
        private Boolean baselineMissing;
    }
}
