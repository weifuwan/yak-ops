package io.yak.ops.service.dataquality.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.extract.master.transportor.DataQualityRuleResultReport;
import io.yak.ops.plugin.task.api.enums.TaskExecutionStatus;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
    private WorkflowInstanceDao workflowInstanceDao;

    @InjectMocks
    private DataQualityExecutionReportServiceImpl service;

    @Test
    void startReportAttachesPrecreatedExecutionAndMarksRunning() {
        TaskInstance task = dataQualityTask();
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO precreated = precreatedExecution();
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-manual-1", 1001L))
                .thenReturn(precreated);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);

        DataQualityReportAck ack = service.acceptReport(startReport().build());

        assertTrue(ack.isAccepted());
        assertEquals("ACCEPTED", ack.getResult());
        ArgumentCaptor<QualityExecutionPO> captor = ArgumentCaptor.forClass(QualityExecutionPO.class);
        verify(qualityExecutionDao).updateById(captor.capture());
        assertEquals(42, captor.getValue().getTaskInstanceId().intValue());
        assertEquals(DataQualityExecutionStatus.RUNNING, captor.getValue().getExecutionStatus());
        assertEquals(DataQualityCheckResult.RUNNING, captor.getValue().getCheckResult());
        verify(qualityRuleExecutionDao, never()).insertBatch(any());
    }

    @Test
    void finalReportPersistsRulesAggregatesResultAndUpdatesMonitorProjection() {
        TaskInstance task = dataQualityTask();
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO precreated = precreatedExecution();
        precreated.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        precreated.setStartedAt(new Date(System.currentTimeMillis() - 1000L));
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-manual-1", 1001L))
                .thenReturn(precreated);
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setId(1L);
        monitor.setProjectCode(1001L);
        when(qualityMonitorDao.queryByIdAndProjectCode(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);

        DataQualityReportRequest request = finalReport()
                .rules(Arrays.asList(
                        rule("PASSED", null),
                        rule("NOT_PASSED", "expected > 0"),
                        rule("NOT_RUN", null)))
                .build();
        DataQualityReportAck ack = service.acceptReport(request);

        assertTrue(ack.isAccepted());
        ArgumentCaptor<QualityExecutionPO> captor = ArgumentCaptor.forClass(QualityExecutionPO.class);
        verify(qualityExecutionDao).updateById(captor.capture());
        QualityExecutionPO saved = captor.getValue();
        assertEquals(DataQualityExecutionStatus.SUCCESS, saved.getExecutionStatus());
        assertEquals(DataQualityCheckResult.NOT_PASSED, saved.getCheckResult());
        assertEquals(3, saved.getTotalRules().intValue());
        assertEquals(1, saved.getPassedRules().intValue());
        assertEquals(1, saved.getFailedRules().intValue());
        assertEquals(0, saved.getErrorRules().intValue());
        assertEquals(1, saved.getNotRunRules().intValue());
        verify(qualityRuleExecutionDao).deleteByExecutionId(5L);
        verify(qualityRuleExecutionDao).insertBatch(any());
        verify(qualityMonitorDao).updateLastResult(eq(1L), eq(1001L), eq("exec-manual-1"),
                eq(DataQualityCheckResult.NOT_PASSED), any(Date.class), any(Date.class));
    }

    @Test
    void duplicateFinalReportIsIdempotent() {
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(dataQualityTask());
        QualityExecutionPO finished = precreatedExecution();
        finished.setExecutionStatus(DataQualityExecutionStatus.SUCCESS);
        finished.setCheckResult(DataQualityCheckResult.PASSED);
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-manual-1", 1001L))
                .thenReturn(finished);

        DataQualityReportAck ack = service.acceptReport(finalReport()
                .rules(Collections.singletonList(rule("PASSED", null)))
                .build());

        assertTrue(ack.isAccepted());
        assertEquals("FINAL_ALREADY_ACCEPTED", ack.getResult());
        verify(qualityRuleExecutionDao, never()).insertBatch(any());
        verify(qualityExecutionDao, never()).updateById(any());
    }

    @Test
    void finalReportWithoutStartPersistsExecutionBeforeRuleRows() {
        TaskInstance task = dataQualityTask();
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setId(1L);
        monitor.setProjectCode(1001L);
        when(qualityMonitorDao.queryByIdAndProjectCode(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.insert(any(QualityExecutionPO.class))).thenAnswer(invocation -> {
            QualityExecutionPO execution = invocation.getArgument(0);
            execution.setId(6L);
            return 1;
        });

        DataQualityReportAck ack = service.acceptReport(finalReport()
                .rules(Collections.singletonList(rule("PASSED", null)))
                .build());

        assertTrue(ack.isAccepted());
        ArgumentCaptor<QualityExecutionPO> executionCaptor = ArgumentCaptor.forClass(QualityExecutionPO.class);
        verify(qualityExecutionDao).insert(executionCaptor.capture());
        assertEquals(DataQualityExecutionStatus.SUCCESS, executionCaptor.getValue().getExecutionStatus());
        ArgumentCaptor<java.util.List<io.yak.ops.dao.entity.QualityRuleExecutionPO>> rulesCaptor =
                ArgumentCaptor.forClass(java.util.List.class);
        verify(qualityRuleExecutionDao).insertBatch(rulesCaptor.capture());
        assertEquals(6L, rulesCaptor.getValue().get(0).getExecutionId().longValue());
    }

    @Test
    void rejectsReportFromAnotherProject() {
        TaskInstance task = dataQualityTask();
        task.setProjectCode(2002L);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);

        DataQualityReportAck ack = service.acceptReport(startReport().build());

        assertFalse(ack.isAccepted());
        verify(qualityExecutionDao, never()).queryByExecutionNoAndProjectCode(eq("exec-manual-1"), anyLong());
    }

    @Test
    void rejectsReportWithWrongWorkflowInstance() {
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(dataQualityTask());

        DataQualityReportAck ack = service.acceptReport(startReport().workflowInstanceId(8).build());

        assertFalse(ack.isAccepted());
        verify(qualityExecutionDao, never()).queryByExecutionNoAndProjectCode(eq("exec-manual-1"), anyLong());
    }

    @Test
    void retryAttemptTakesOverSupersededManualExecution() {
        TaskInstance current = dataQualityTask();
        current.setId(43);
        current.setRetryTimes(1);
        TaskInstance previous = dataQualityTask();
        previous.setFlag(Flag.NO);
        when(taskInstanceDao.queryByIdForUpdate(43)).thenReturn(current);
        when(taskInstanceDao.queryById(42)).thenReturn(previous);
        QualityExecutionPO failed = precreatedExecution();
        failed.setExecutionStatus(DataQualityExecutionStatus.FAILED);
        failed.setTaskInstanceId(42);
        when(qualityExecutionDao.queryByExecutionNoAndProjectCode("exec-manual-1", 1001L))
                .thenReturn(failed);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);

        DataQualityReportAck ack = service.acceptReport(startReport().taskInstanceId(43).build());

        assertTrue(ack.isAccepted());
        assertEquals("ACCEPTED", ack.getResult());
        ArgumentCaptor<QualityExecutionPO> captor = ArgumentCaptor.forClass(QualityExecutionPO.class);
        verify(qualityExecutionDao).updateById(captor.capture());
        assertEquals(43, captor.getValue().getTaskInstanceId().intValue());
        assertEquals(DataQualityExecutionStatus.RUNNING, captor.getValue().getExecutionStatus());
    }

    @Test
    void finalizeUnreportedMarksActiveExecutionFailed() {
        TaskInstance task = dataQualityTask();
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);
        QualityExecutionPO active = precreatedExecution();
        active.setExecutionStatus(DataQualityExecutionStatus.RUNNING);
        active.setStartedAt(new Date(System.currentTimeMillis() - 1000L));
        when(qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(42, 1001L)).thenReturn(active);
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setId(1L);
        when(qualityMonitorDao.queryByIdAndProjectCode(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.updateById(any(QualityExecutionPO.class))).thenReturn(true);

        service.finalizeUnreported(42, "worker stopped");

        ArgumentCaptor<QualityExecutionPO> captor = ArgumentCaptor.forClass(QualityExecutionPO.class);
        verify(qualityExecutionDao).updateById(captor.capture());
        assertEquals(DataQualityExecutionStatus.FAILED, captor.getValue().getExecutionStatus());
        assertEquals(DataQualityCheckResult.ERROR, captor.getValue().getCheckResult());
        assertTrue(captor.getValue().getErrorMessage().contains("worker stopped"));
        verify(qualityMonitorDao).updateLastResult(eq(1L), eq(1001L), eq("exec-manual-1"),
                eq(DataQualityCheckResult.ERROR), any(Date.class), any(Date.class));
    }

    @Test
    void finalizeUnreportedIgnoresSuccessfulTask() {
        TaskInstance task = dataQualityTask();
        task.setState(TaskExecutionStatus.SUCCESS);
        when(taskInstanceDao.queryByIdForUpdate(42)).thenReturn(task);

        service.finalizeUnreported(42, "ignored");

        verify(qualityExecutionDao, never()).updateById(any());
    }

    private static TaskInstance dataQualityTask() {
        TaskInstance task = new TaskInstance();
        task.setId(42);
        task.setTaskType("DATA_QUALITY");
        task.setProjectCode(1001L);
        task.setTaskCode(99L);
        task.setWorkflowInstanceId(7);
        task.setState(TaskExecutionStatus.RUNNING_EXECUTION);
        task.setTaskParams("{\"monitorId\":1,\"table\":\"dim_order\",\"datasource\":1}");
        return task;
    }

    private static QualityExecutionPO precreatedExecution() {
        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setId(5L);
        execution.setProjectCode(1001L);
        execution.setExecutionNo("exec-manual-1");
        execution.setMonitorId(1L);
        execution.setMonitorName("monitor");
        execution.setDatasourceId(1);
        execution.setTableName("dim_order");
        execution.setTriggerType(io.yak.ops.common.enums.DataQualityTriggerType.MANUAL);
        execution.setExecutionStatus(DataQualityExecutionStatus.WAITING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setOperatorName("tester");
        execution.setQueuedAt(new Date(System.currentTimeMillis() - 2000L));
        return execution;
    }

    private static DataQualityReportRequest.DataQualityReportRequestBuilder startReport() {
        return DataQualityReportRequest.builder()
                .protocolVersion(1)
                .reportType("START")
                .executionNo("exec-manual-1")
                .taskInstanceId(42)
                .projectCode(1001L)
                .monitorId(1L)
                .monitorName("monitor")
                .datasourceId(1)
                .tableName("dim_order")
                .workflowInstanceId(7)
                .startedAt(System.currentTimeMillis());
    }

    private static DataQualityReportRequest.DataQualityReportRequestBuilder finalReport() {
        return startReport().reportType("FINAL")
                .finishedAt(System.currentTimeMillis())
                .durationMs(1000L);
    }

    private static DataQualityRuleResultReport rule(String result, String error) {
        return DataQualityRuleResultReport.builder()
                .ruleId(1L)
                .ruleName("rule-" + result)
                .ruleType("TABLE_ROW_COUNT")
                .checkResult(result)
                .metricValue("10")
                .expectedValue("> 0")
                .errorMessage(error)
                .durationMs(10L)
                .build();
    }
}
