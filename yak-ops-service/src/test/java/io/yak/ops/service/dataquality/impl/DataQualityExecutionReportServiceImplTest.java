package io.yak.ops.service.dataquality.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.common.enums.AlertType;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@ExtendWith(MockitoExtension.class)
class DataQualityExecutionReportServiceImplTest {

    @Mock
    private QualityExecutionDao qualityExecutionDao;
    @Mock
    private QualityRuleExecutionDao qualityRuleExecutionDao;
    @Mock
    private QualityMonitorDao qualityMonitorDao;
    @Mock
    private TaskInstanceDao taskInstanceDao;
    @Mock
    private AlertDao alertDao;

    @InjectMocks
    private DataQualityExecutionReportServiceImpl service;

    @Test
    void startReportMarksRunningAndCreatesRulePlaceholders() {
        TaskInstance task = dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO execution = precreatedExecution();
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(execution);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);
        when(qualityRuleExecutionDao.queryByExecutionId(5L)).thenReturn(Collections.emptyList());

        DataQualityReportAck ack = service.acceptReport(startReport().build());

        assertTrue(ack.isAccepted());
        assertEquals("ACCEPTED", ack.getResult());
        assertEquals(DataQualityExecutionStatus.RUNNING, execution.getExecutionStatus());
        assertEquals(DataQualityCheckResult.RUNNING, execution.getCheckResult());
        assertEquals(42, execution.getTaskInstanceId().intValue());
        ArgumentCaptor<List<QualityRuleExecutionPO>> captor = listCaptor();
        verify(qualityRuleExecutionDao).insertBatch(captor.capture());
        assertEquals(2, captor.getValue().size());
        assertEquals(DataQualityCheckResult.RUNNING, captor.getValue().get(0).getCheckResult());
        assertEquals("规则A", captor.getValue().get(0).getRuleName());
        assertEquals("表行数-固定值 <=0 >0", captor.getValue().get(0).getThresholdSummary());
    }

    @Test
    void finalReportPersistsGradedResultsDispositionsAndAlert() {
        TaskInstance task = dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO execution = precreatedExecution();
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setStartedAt(new Date(System.currentTimeMillis() - 1000L));
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(execution);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);
        when(qualityRuleExecutionDao.queryByExecutionId(5L)).thenReturn(Collections.emptyList());

        DataQualityReportRequest request = finalReport()
                .rules(Arrays.asList(
                        DataQualityRuleResultReport.builder()
                                .ruleId(101L).checkResult("RED").metricValue("0条")
                                .resultMessage("表行数-固定值 <= 0").executedSql("SELECT COUNT(*)")
                                .durationMs(15L).startedAt(System.currentTimeMillis() - 20L)
                                .finishedAt(System.currentTimeMillis()).build(),
                        DataQualityRuleResultReport.builder()
                                .ruleId(102L).checkResult("PASSED").metricValue("5条")
                                .resultMessage("空值行数-固定值 <= 0").durationMs(10L).build()))
                .build();
        DataQualityReportAck ack = service.acceptReport(request);

        assertTrue(ack.isAccepted());
        assertEquals(DataQualityExecutionStatus.SUCCESS, execution.getExecutionStatus());
        assertEquals(DataQualityCheckResult.RED, execution.getCheckResult());
        assertEquals(2, execution.getTotalRules().intValue());
        assertEquals(1, execution.getPassedRules().intValue());
        assertEquals(1, execution.getRedRules().intValue());
        assertEquals(0, execution.getOrangeRules().intValue());
        assertEquals(0, execution.getCheckFailedRules().intValue());
        assertEquals(DataQualityIssueDisposition.BLOCK_AND_ALERT, execution.getIssueDisposition());

        ArgumentCaptor<List<QualityRuleExecutionPO>> rowsCaptor = listCaptor();
        verify(qualityRuleExecutionDao, never()).deleteByExecutionId(5L);
        verify(qualityRuleExecutionDao).insertBatch(rowsCaptor.capture());
        List<QualityRuleExecutionPO> rows = rowsCaptor.getValue();
        assertEquals(DataQualityIssueDisposition.BLOCK_AND_ALERT, rows.get(0).getIssueDisposition());
        assertEquals(DataQualityHandleStatus.UNHANDLED, rows.get(0).getHandleStatus());
        assertEquals("rule-owner", rows.get(0).getOwnerName());
        assertEquals("表行数-固定值 <= 0", rows.get(0).getResultMessage());
        assertEquals(DataQualityIssueDisposition.NONE, rows.get(1).getIssueDisposition());
        assertEquals(DataQualityHandleStatus.NONE, rows.get(1).getHandleStatus());
        verify(qualityMonitorDao).updateLastResult(eq(1L), eq(1001L), eq("exec-1"),
                eq(DataQualityCheckResult.RED), any(Date.class), any(Date.class));

        ArgumentCaptor<Alert> alertCaptor = ArgumentCaptor.forClass(Alert.class);
        verify(alertDao).addAlert(alertCaptor.capture());
        Alert alert = alertCaptor.getValue();
        assertEquals(AlertType.DATA_QUALITY_ALERT, alert.getAlertType());
        assertEquals(Integer.valueOf(9), alert.getAlertGroupId());
        assertTrue(alert.getContent().contains("规则A"));
        assertFalse(alert.getContent().contains("规则B"));
    }

    @Test
    void finalReportPersistsComparisonEvidence() {
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION));
        QualityExecutionPO execution = precreatedExecution();
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setStartedAt(new Date(System.currentTimeMillis() - 1000L));
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(execution);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);
        when(qualityRuleExecutionDao.queryByExecutionId(5L)).thenReturn(Collections.emptyList());

        DataQualityReportRequest request = finalReport()
                .rules(Arrays.asList(
                        DataQualityRuleResultReport.builder()
                                .ruleId(101L).checkResult("PASSED").metricValue("0.5")
                                .rawMetricValue("3").baselineValue("2").baselineDate("2026-12-20")
                                .baselineMissing(false).compareMetricValue("2")
                                .compareSql("SELECT COUNT(*) FROM prev")
                                .executedSql("SELECT COUNT(*) FROM cur").durationMs(5L).build(),
                        DataQualityRuleResultReport.builder()
                                .ruleId(102L).checkResult("CHECK_FAILED").metricValue("5条")
                                .rawMetricValue("5").baselineDate("2026-12-19").baselineMissing(true)
                                .errorMessage("缺少基准数据").durationMs(4L).build()))
                .build();
        DataQualityReportAck ack = service.acceptReport(request);

        assertTrue(ack.isAccepted());
        ArgumentCaptor<List<QualityRuleExecutionPO>> rowsCaptor = listCaptor();
        verify(qualityRuleExecutionDao).insertBatch(rowsCaptor.capture());
        List<QualityRuleExecutionPO> rows = rowsCaptor.getValue();
        QualityRuleExecutionPO evidence = rows.get(0);
        assertEquals("3", evidence.getRawMetricValue());
        assertEquals("2", evidence.getBaselineValue());
        assertEquals(java.sql.Date.valueOf("2026-12-20"), evidence.getBaselineDate());
        assertEquals(Boolean.FALSE, evidence.getBaselineMissing());
        assertEquals("2", evidence.getCompareMetricValue());
        assertEquals("SELECT COUNT(*) FROM prev", evidence.getCompareSql());
        QualityRuleExecutionPO missing = rows.get(1);
        assertEquals("5", missing.getRawMetricValue());
        assertEquals(java.sql.Date.valueOf("2026-12-19"), missing.getBaselineDate());
        assertEquals(Boolean.TRUE, missing.getBaselineMissing());
        assertNull(missing.getBaselineValue());
        assertEquals("缺少基准数据", missing.getErrorMessage());
    }

    @Test
    void finalReportFallsBackToSnapshotBaselineWhenWorkerOmitsBaselineFields() {
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION));
        QualityExecutionPO execution = precreatedExecution();
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setTaskParamsSnapshot(snapshotJson().replace("\"enabled\":true",
                "\"enabled\":true,\"baselineValue\":\"7\",\"baselineDate\":\"2026-12-19\","
                        + "\"baselineMissing\":false"));
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(execution);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);
        when(qualityRuleExecutionDao.queryByExecutionId(5L)).thenReturn(Collections.emptyList());

        DataQualityReportRequest request = finalReport()
                .rules(Collections.singletonList(
                        DataQualityRuleResultReport.builder()
                                .ruleId(101L).checkResult("PASSED").metricValue("1条")
                                .durationMs(5L).build()))
                .build();
        DataQualityReportAck ack = service.acceptReport(request);

        assertTrue(ack.isAccepted());
        ArgumentCaptor<List<QualityRuleExecutionPO>> rowsCaptor = listCaptor();
        verify(qualityRuleExecutionDao).insertBatch(rowsCaptor.capture());
        QualityRuleExecutionPO row = rowsCaptor.getValue().get(0);
        assertEquals("7", row.getBaselineValue());
        assertEquals(java.sql.Date.valueOf("2026-12-19"), row.getBaselineDate());
        assertEquals(Boolean.FALSE, row.getBaselineMissing());
    }

    @Test
    void finalReportIsIdempotentForTerminalExecution() {
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION));
        QualityExecutionPO execution = precreatedExecution();
        execution.setTaskInstanceId(42);
        execution.setExecutionStatus(DataQualityExecutionStatus.SUCCESS);
        execution.setCheckResult(DataQualityCheckResult.PASSED);
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(execution);

        DataQualityReportAck ack = service.acceptReport(finalReport().build());

        assertTrue(ack.isAccepted());
        assertEquals("FINAL_ALREADY_ACCEPTED", ack.getResult());
        verify(qualityExecutionDao, never()).updateById(any());
        verify(qualityRuleExecutionDao, never()).updateById(any(QualityRuleExecutionPO.class));
        verify(qualityRuleExecutionDao, never()).insertBatch(anyList());
        verify(qualityRuleExecutionDao, never()).deleteById(any(Long.class));
        verify(alertDao, never()).addAlert(any());
    }

    @Test
    void finalReportPreservesRuleExecutionIdentityAndHandlingStatus() {
        TaskInstance task = dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO execution = precreatedExecution();
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(execution);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);
        QualityRuleExecutionPO existing = new QualityRuleExecutionPO();
        existing.setId(77L);
        existing.setRuleId(101L);
        existing.setHandleStatus(DataQualityHandleStatus.HANDLED);
        existing.setCreateTime(new Date(1000L));
        when(qualityRuleExecutionDao.queryByExecutionId(5L))
                .thenReturn(new ArrayList<>(Collections.singletonList(existing)));
        when(qualityRuleExecutionDao.updateById(any(QualityRuleExecutionPO.class))).thenReturn(true);

        DataQualityReportRequest request = finalReport()
                .rules(Collections.singletonList(
                        DataQualityRuleResultReport.builder()
                                .ruleId(101L).checkResult("RED").metricValue("0条")
                                .resultMessage("表行数-固定值 <= 0").durationMs(5L).build()))
                .build();
        DataQualityReportAck ack = service.acceptReport(request);

        assertTrue(ack.isAccepted());
        ArgumentCaptor<QualityRuleExecutionPO> updateCaptor =
                ArgumentCaptor.forClass(QualityRuleExecutionPO.class);
        verify(qualityRuleExecutionDao).updateById(updateCaptor.capture());
        assertEquals(Long.valueOf(77L), updateCaptor.getValue().getId());
        assertEquals(DataQualityHandleStatus.HANDLED, updateCaptor.getValue().getHandleStatus());
        assertEquals(new Date(1000L), updateCaptor.getValue().getCreateTime());
        ArgumentCaptor<List<QualityRuleExecutionPO>> insertCaptor = listCaptor();
        verify(qualityRuleExecutionDao).insertBatch(insertCaptor.capture());
        assertEquals(1, insertCaptor.getValue().size());
        assertEquals(Long.valueOf(102L), insertCaptor.getValue().get(0).getRuleId());
    }

    @Test
    void rejectsReportForUnknownExecution() {
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(dataQualityTask(TaskExecutionStatus.RUNNING_EXECUTION));
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-1", 1001L)).thenReturn(null);

        DataQualityReportAck ack = service.acceptReport(startReport().build());

        assertFalse(ack.isAccepted());
        assertEquals("Unknown quality execution", ack.getMessage());
    }

    @Test
    void finalizeUnreportedMarksExecutionAndPlaceholdersFailed() {
        TaskInstance task = dataQualityTask(TaskExecutionStatus.FAILURE);
        task.setStartTime(new Date(System.currentTimeMillis() - 1000L));
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO execution = precreatedExecution();
        execution.setTaskInstanceId(42);
        execution.setWorkflowInstanceId(7);
        execution.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        execution.setStartedAt(task.getStartTime());
        when(qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(42, 1001L)).thenReturn(execution);
        QualityRuleExecutionPO placeholder = new QualityRuleExecutionPO();
        placeholder.setId(1L);
        placeholder.setCheckResult(DataQualityCheckResult.RUNNING);
        when(qualityRuleExecutionDao.queryByExecutionId(5L))
                .thenReturn(new ArrayList<>(Collections.singletonList(placeholder)));
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);

        service.finalizeUnreported(42, "task killed");

        assertEquals(DataQualityExecutionStatus.FAILED, execution.getExecutionStatus());
        assertEquals(DataQualityCheckResult.CHECK_FAILED, execution.getCheckResult());
        assertEquals(1, execution.getCheckFailedRules().intValue());
        assertEquals("task killed", execution.getErrorMessage());
        verify(qualityRuleExecutionDao, times(1)).updateById(any(QualityRuleExecutionPO.class));
        assertEquals(DataQualityCheckResult.CHECK_FAILED, placeholder.getCheckResult());
        assertEquals(DataQualityHandleStatus.UNHANDLED, placeholder.getHandleStatus());
        verify(qualityMonitorDao).updateLastResult(eq(1L), eq(1001L), eq("exec-1"),
                eq(DataQualityCheckResult.CHECK_FAILED), any(Date.class), any(Date.class));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<List<QualityRuleExecutionPO>> listCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
    }

    private static TaskInstance dataQualityTask(TaskExecutionStatus state) {
        TaskInstance task = new TaskInstance();
        task.setId(42);
        task.setTaskType("DATA_QUALITY");
        task.setProjectCode(1001L);
        task.setWorkflowInstanceId(7);
        task.setState(state);
        TaskInstance copy = task;
        return copy;
    }

    private static QualityExecutionPO precreatedExecution() {
        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setId(5L);
        execution.setProjectCode(1001L);
        execution.setExecutionNo("exec-1");
        execution.setMonitorId(1L);
        execution.setMonitorName("订单监控");
        execution.setAlertGroupId(9);
        execution.setExecutionStatus(DataQualityExecutionStatus.WAITING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setTotalRules(2);
        execution.setTaskParamsSnapshot(snapshotJson());
        return execution;
    }

    private static DataQualityReportRequest.DataQualityReportRequestBuilder startReport() {
        return DataQualityReportRequest.builder()
                .protocolVersion(1)
                .reportType("START")
                .executionNo("exec-1")
                .taskInstanceId(42)
                .projectCode(1001L)
                .monitorId(1L)
                .workflowInstanceId(7)
                .startedAt(System.currentTimeMillis());
    }

    private static DataQualityReportRequest.DataQualityReportRequestBuilder finalReport() {
        return DataQualityReportRequest.builder()
                .protocolVersion(1)
                .reportType("FINAL")
                .executionNo("exec-1")
                .taskInstanceId(42)
                .projectCode(1001L)
                .monitorId(1L)
                .workflowInstanceId(7)
                .startedAt(System.currentTimeMillis() - 1000L)
                .finishedAt(System.currentTimeMillis())
                .durationMs(1000L)
                .canceled(false)
                .rules(Collections.emptyList());
    }

    private static String snapshotJson() {
        ObjectNode root = JSONUtils.createObjectNode();
        root.put("monitorId", 1L);
        root.put("monitorName", "订单监控");
        root.put("executionNo", "exec-1");
        ArrayNode blockPolicy = JSONUtils.createArrayNode();
        blockPolicy.add("STRONG:RED");
        root.set("blockPolicy", blockPolicy);
        ArrayNode alertPolicy = JSONUtils.createArrayNode();
        alertPolicy.add("STRONG:RED");
        alertPolicy.add("WEAK:CHECK_FAILED");
        root.set("alertPolicy", alertPolicy);
        ArrayNode rules = JSONUtils.createArrayNode();
        rules.add(ruleNode(101L, "规则A", "STRONG", "COMPLETENESS"));
        rules.add(ruleNode(102L, "规则B", "WEAK", "COMPLETENESS"));
        root.set("rules", rules);
        return JSONUtils.toJsonString(root);
    }

    private static ObjectNode ruleNode(long ruleId, String ruleName, String severity, String dimension) {
        ObjectNode rule = JSONUtils.createObjectNode();
        rule.put("ruleId", ruleId);
        rule.put("ruleName", ruleName);
        rule.put("templateCode", "TABLE_ROW_COUNT_FIXED");
        rule.put("templateName", "表行数-固定值");
        rule.put("ruleScope", "TABLE");
        rule.put("qualityDimension", dimension);
        rule.put("severity", severity);
        rule.put("owner", "rule-owner");
        rule.put("thresholdSummary", "表行数-固定值 <=0 >0");
        ArrayNode thresholds = JSONUtils.createArrayNode();
        ObjectNode red = JSONUtils.createObjectNode();
        red.put("level", "RED");
        red.put("operator", "LTE");
        red.put("value", "0");
        thresholds.add(red);
        rule.set("thresholds", thresholds);
        rule.put("enabled", true);
        return rule;
    }
}
