package io.yak.ops.service.dataquality.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityCompareMode;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorCompareDatasetPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.dao.repository.quality.QualityMonitorCompareDatasetDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;
import io.yak.ops.spi.enums.DbType;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataQualityMonitorExecutionServiceImplTest {

    @Mock
    private QualityMonitorDao qualityMonitorDao;
    @Mock
    private QualityRuleDao qualityRuleDao;
    @Mock
    private QualityExecutionDao qualityExecutionDao;
    @Mock
    private QualityRuleExecutionDao qualityRuleExecutionDao;
    @Mock
    private QualityMonitorCompareDatasetDao qualityMonitorCompareDatasetDao;
    @Mock
    private QualityMetadataDao qualityMetadataDao;
    @Mock
    private DataSourceDao dataSourceDao;

    @InjectMocks
    private DataQualityMonitorExecutionServiceImpl service;

    @Test
    void preparesManualExecutionWithFrozenTargetAndRuleSnapshot() {
        QualityMonitorPO monitor = monitor();
        monitor.setBlockPolicyJson("[\"STRONG:RED\"]");
        monitor.setAlertPolicyJson("[\"STRONG:RED\",\"WEAK:CHECK_FAILED\"]");
        monitor.setAlertGroupId(8);
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(1L, 1001L)).thenReturn(null);
        when(qualityRuleDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(enabledRule(), disabledRule()));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-1")).thenReturn(published());
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryById(10)).thenReturn(dataSource);

        QualityExecutionPO execution = service.prepareManualExecution(1001L, 1L, "tester",
                LocalDate.of(2026, 12, 21));

        assertNotNull(execution);
        assertEquals(DataQualityTriggerType.MANUAL, execution.getTriggerType());
        assertEquals(DataQualityExecutionStatus.WAITING, execution.getExecutionStatus());
        assertEquals(DataQualityCheckResult.RUNNING, execution.getCheckResult());
        assertEquals(1, execution.getTotalRules().intValue());
        assertEquals(DataQualityIssueDisposition.NONE, execution.getIssueDisposition());
        assertEquals("publish-1", execution.getPublishId());
        assertEquals("dim_order", execution.getTableName());
        assertEquals("warehouse", execution.getDatabaseName());
        assertEquals("owner-1", execution.getTableOwner());
        assertEquals(Integer.valueOf(8), execution.getAlertGroupId());
        String snapshot = execution.getTaskParamsSnapshot();
        assertNotNull(snapshot);
        assertTrue(snapshot.contains("\"monitorId\":1"));
        assertTrue(snapshot.contains("\"executionNo\":\"" + execution.getExecutionNo() + "\""));
        assertTrue(snapshot.contains("\"businessDate\":\"2026-12-21\""));
        assertTrue(snapshot.contains("\"templateCode\":\"TABLE_ROW_COUNT_FIXED\""));
        assertTrue(snapshot.contains("\"ruleId\":101"));
        assertTrue(snapshot.contains("\"owner\":\"rule-owner\""));
        assertTrue(snapshot.contains("\"thresholds\":["));
        assertTrue(snapshot.contains("\"enforceBlocking\":false"));
        assertTrue(snapshot.contains("\"compareMode\":\"FIXED\""));
        assertTrue(snapshot.contains("\"blockPolicy\":[\"STRONG:RED\"]"));
        assertTrue(snapshot.contains("\"alertPolicy\":[\"STRONG:RED\",\"WEAK:CHECK_FAILED\"]"));
        assertTrue(!snapshot.contains("\"ruleId\":102"));
        ArgumentCaptor<QualityExecutionPO> captor = ArgumentCaptor.forClass(QualityExecutionPO.class);
        verify(qualityExecutionDao).insert(captor.capture());
        assertEquals(execution.getExecutionNo(), captor.getValue().getExecutionNo());
    }

    @Test
    void manualRunRejectsWhenMonitorAlreadyActive() {
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L))
                .thenReturn(monitor());
        when(qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(1L, 1001L))
                .thenReturn(new QualityExecutionPO());
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> service.prepareManualExecution(1001L, 1L, "tester", LocalDate.of(2026, 12, 21)));
        assertEquals("该质量监控已有运行中的执行记录", exception.getMessage());
    }

    @Test
    void preparesWorkflowTaskExecutionWithBlockEnforcementSnapshot() {
        QualityMonitorPO monitor = monitor();
        monitor.setBlockEnforcementEnabled(true);
        monitor.setBlockPolicyJson("[\"STRONG:RED\"]");
        monitor.setAlertPolicyJson("[\"STRONG:RED\"]");
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(55, 1001L)).thenReturn(null);
        when(qualityRuleDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(enabledRule()));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-1")).thenReturn(published());
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryById(10)).thenReturn(dataSource);
        Date businessDate = Date.from(LocalDate.of(2026, 12, 21)
                .atStartOfDay(ZoneId.systemDefault()).toInstant());

        QualityExecutionPO execution = service.prepareWorkflowTaskExecution(
                1001L, 1L, 40001L, 50001L, 7, 55, businessDate, "workflow");

        assertEquals(DataQualityTriggerType.WORKFLOW_TASK, execution.getTriggerType());
        assertEquals(Long.valueOf(40001L), execution.getSourceWorkflowDefinitionCode());
        assertEquals(Long.valueOf(50001L), execution.getSourceTaskCode());
        assertEquals(Integer.valueOf(7), execution.getSourceWorkflowInstanceId());
        assertEquals(Integer.valueOf(55), execution.getTaskInstanceId());
        String snapshot = execution.getTaskParamsSnapshot();
        assertTrue(snapshot.contains("\"enforceBlocking\":true"));
        assertTrue(snapshot.contains("\"businessDate\":\"2026-12-21\""));
        verify(qualityExecutionDao).insert(any(QualityExecutionPO.class));
    }

    @Test
    void freezesCompareDatasetsAndValidatesRuleReferences() {
        QualityMonitorPO monitor = monitor();
        QualityRulePO rule = compareRule("TABLE_ROW_COUNT_COMPARE_DIFF", "prev");
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(1L, 1001L)).thenReturn(null);
        when(qualityRuleDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(rule));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-1")).thenReturn(published());
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-2"))
                .thenReturn(comparePublished("table-2", "dim_order_prev", 10));
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryById(10)).thenReturn(dataSource);
        QualityMonitorCompareDatasetPO stored = new QualityMonitorCompareDatasetPO();
        stored.setProjectCode(1001L);
        stored.setMonitorId(1L);
        stored.setCompareName("prev");
        stored.setDimensionTableId("table-2");
        stored.setFilterCondition("status = 'PAID'");
        when(qualityMonitorCompareDatasetDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(stored));

        QualityExecutionPO execution = service.prepareManualExecution(1001L, 1L, "tester",
                LocalDate.of(2026, 12, 21));

        String snapshot = execution.getTaskParamsSnapshot();
        assertTrue(snapshot.contains("\"compareDatasets\":["));
        assertTrue(snapshot.contains("\"compareName\":\"prev\""));
        assertTrue(snapshot.contains("\"dimensionTableId\":\"table-2\""));
        assertTrue(snapshot.contains("\"publishId\":\"publish-2\""));
        assertTrue(snapshot.contains("\"table\":\"dim_order_prev\""));
        assertTrue(snapshot.contains("\"filterCondition\":\"status = 'PAID'\""));
        assertTrue(snapshot.contains("\"templateCode\":\"TABLE_ROW_COUNT_COMPARE_DIFF\""));
        assertTrue(snapshot.contains("\"params\":{\"compareDatasetName\":\"prev\"}"));
    }

    @Test
    void rejectsCompareDatasetDatasourceMismatchAndMissingReference() {
        QualityMonitorPO monitor = monitor();
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(1L, 1001L)).thenReturn(null);
        when(qualityRuleDao.queryByMonitorId(1001L, 1L))
                .thenReturn(List.of(compareRule("TABLE_ROW_COUNT_COMPARE_DIFF", "prev")));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-1")).thenReturn(published());
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryById(10)).thenReturn(dataSource);
        QualityMonitorCompareDatasetPO stored = new QualityMonitorCompareDatasetPO();
        stored.setProjectCode(1001L);
        stored.setMonitorId(1L);
        stored.setCompareName("prev");
        stored.setDimensionTableId("table-2");
        when(qualityMonitorCompareDatasetDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(stored));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-2"))
                .thenReturn(comparePublished("table-2", "dim_order_prev", 11));
        IllegalStateException mismatch = assertThrows(IllegalStateException.class,
                () -> service.prepareManualExecution(1001L, 1L, "tester", LocalDate.of(2026, 12, 21)));
        assertTrue(mismatch.getMessage().contains("数据源不一致"));

        stored.setCompareName("other");
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-2"))
                .thenReturn(comparePublished("table-2", "dim_order_prev", 10));
        IllegalStateException missing = assertThrows(IllegalStateException.class,
                () -> service.prepareManualExecution(1001L, 1L, "tester", LocalDate.of(2026, 12, 21)));
        assertTrue(missing.getMessage().contains("引用的对比数据集不存在"));
    }

    @Test
    void resolvesPeriodicBaselineFromHistoricalRuleExecution() {
        QualityMonitorPO monitor = monitor();
        QualityRulePO rule = enabledRule();
        rule.setCompareMode(DataQualityCompareMode.PERIOD_RATIO);
        rule.setBaselineDays(2);
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(1L, 1001L)).thenReturn(null);
        when(qualityRuleDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(rule));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-1")).thenReturn(published());
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryById(10)).thenReturn(dataSource);
        when(qualityRuleExecutionDao.queryRecentMetricValues(1001L, 101L,
                java.sql.Date.valueOf(LocalDate.of(2026, 12, 19)), 50))
                .thenReturn(List.of("not-a-number", "2行"));

        QualityExecutionPO execution = service.prepareManualExecution(1001L, 1L, "tester",
                LocalDate.of(2026, 12, 21));

        String snapshot = execution.getTaskParamsSnapshot();
        assertTrue(snapshot.contains("\"compareMode\":\"PERIOD_RATIO\""));
        assertTrue(snapshot.contains("\"baselineDays\":2"));
        assertTrue(snapshot.contains("\"baselineDate\":\"2026-12-19\""));
        assertTrue(snapshot.contains("\"baselineMissing\":false"));
        assertTrue(snapshot.contains("\"baselineValue\":\"2\""));
    }

    @Test
    void marksPeriodicBaselineMissingWhenNoHistoricalValueExists() {
        QualityMonitorPO monitor = monitor();
        QualityRulePO rule = enabledRule();
        rule.setCompareMode(DataQualityCompareMode.PERIOD_DIFF);
        rule.setBaselineDays(1);
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(1L, 1001L)).thenReturn(null);
        when(qualityRuleDao.queryByMonitorId(1001L, 1L)).thenReturn(List.of(rule));
        when(qualityMetadataDao.queryPublishedTable(1001L, "table-1")).thenReturn(published());
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryById(10)).thenReturn(dataSource);
        when(qualityRuleExecutionDao.queryRecentMetricValues(1001L, 101L,
                java.sql.Date.valueOf(LocalDate.of(2026, 12, 20)), 50)).thenReturn(List.of());

        QualityExecutionPO execution = service.prepareManualExecution(1001L, 1L, "tester",
                LocalDate.of(2026, 12, 21));

        String snapshot = execution.getTaskParamsSnapshot();
        assertTrue(snapshot.contains("\"compareMode\":\"PERIOD_DIFF\""));
        assertTrue(snapshot.contains("\"baselineDate\":\"2026-12-20\""));
        assertTrue(snapshot.contains("\"baselineMissing\":true"));
        assertFalse(snapshot.contains("\"baselineValue\""));
    }

    @Test
    void reusesActiveWorkflowTaskExecutionForSameTaskInstance() {
        QualityMonitorPO monitor = monitor();
        QualityExecutionPO existing = new QualityExecutionPO();
        existing.setId(88L);
        existing.setExecutionStatus(DataQualityExecutionStatus.WAITING);
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(1L, 1001L)).thenReturn(monitor);
        when(qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(55, 1001L)).thenReturn(existing);

        QualityExecutionPO result = service.prepareWorkflowTaskExecution(
                1001L, 1L, 40001L, 50001L, 7, 55, new Date(), "workflow");

        assertEquals(88L, result.getId().longValue());
        verify(qualityExecutionDao, never()).insert(any(QualityExecutionPO.class));
    }

    @Test
    void markTriggerFailedDelegatesGuardUpdate() {
        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setQueuedAt(new java.util.Date());
        when(qualityExecutionDao.queryByIdAndProjectCode(5L, 1001L)).thenReturn(execution);
        service.markTriggerFailed(5L, 1001L, "trigger failed");
        verify(qualityExecutionDao).markFailedIfUnlinked(eq(5L), eq(1001L), any(java.util.Date.class),
                any(Long.class), eq("trigger failed"), any(java.util.Date.class));
    }

    private static QualityMonitorPO monitor() {
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setId(1L);
        monitor.setProjectCode(1001L);
        monitor.setMonitorName("监控");
        monitor.setDimensionTableId("table-1");
        monitor.setOwnerName("owner");
        monitor.setWorkflowDefinitionCode(30001L);
        monitor.setTaskCode(30001L);
        monitor.setWorkerGroup("default");
        monitor.setTenantCode("default");
        return monitor;
    }

    private static QualityRulePO enabledRule() {
        QualityRulePO rule = new QualityRulePO();
        rule.setId(101L);
        rule.setProjectCode(1001L);
        rule.setDimensionTableId("table-1");
        rule.setRuleName("行数规则");
        rule.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        rule.setTemplateName("表行数-固定值");
        rule.setRuleScope(DataQualityRuleScope.TABLE);
        rule.setQualityDimension(DataQualityQualityDimension.TIMELINESS);
        rule.setSeverity(DataQualitySeverity.WEAK);
        rule.setThresholdsJson("[{\"level\":\"NORMAL\",\"operator\":\"GT\",\"value\":\"0\"},"
                + "{\"level\":\"RED\",\"operator\":\"LTE\",\"value\":\"0\"}]");
        rule.setThresholdSummary("表行数-固定值 <=0 >0");
        rule.setParamsJson("{}");
        rule.setEnabled(true);
        rule.setOwnerName("rule-owner");
        return rule;
    }

    private static QualityRulePO compareRule(String templateCode, String compareDatasetName) {
        QualityRulePO rule = new QualityRulePO();
        rule.setId(201L);
        rule.setProjectCode(1001L);
        rule.setDimensionTableId("table-1");
        rule.setRuleName("对比规则");
        rule.setTemplateCode(templateCode);
        rule.setTemplateName("对比校验");
        rule.setRuleScope(DataQualityRuleScope.TABLE);
        rule.setQualityDimension(DataQualityQualityDimension.ACCURACY);
        rule.setSeverity(DataQualitySeverity.WEAK);
        rule.setThresholdsJson("[{\"level\":\"NORMAL\",\"operator\":\"LTE\",\"value\":\"0\"},"
                + "{\"level\":\"RED\",\"operator\":\"GT\",\"value\":\"0\"}]");
        rule.setThresholdSummary("对比校验 <=0 >0");
        rule.setParamsJson("{\"compareDatasetName\":\"" + compareDatasetName + "\"}");
        rule.setEnabled(true);
        rule.setOwnerName("rule-owner");
        return rule;
    }

    private static PublishedQualityTableRow comparePublished(String dimensionTableId, String tableName,
                                                             int datasourceId) {
        PublishedQualityTableRow row = new PublishedQualityTableRow();
        row.setDimensionTableId(dimensionTableId);
        row.setDimensionTableName(tableName);
        row.setPublishId("publish-2");
        row.setDatasourceId(datasourceId);
        row.setDatasourceName("Doris");
        row.setDatabaseName("warehouse");
        row.setTargetTable(tableName);
        return row;
    }

    private static QualityRulePO disabledRule() {
        QualityRulePO rule = new QualityRulePO();
        rule.setId(102L);
        rule.setRuleName("停用规则");
        rule.setEnabled(false);
        return rule;
    }

    private static PublishedQualityTableRow published() {
        PublishedQualityTableRow row = new PublishedQualityTableRow();
        row.setDimensionTableId("table-1");
        row.setDimensionTableName("dim_order");
        row.setTableCnName("订单模型");
        row.setTableOwner("owner-1");
        row.setPublishId("publish-1");
        row.setDatasourceId(10);
        row.setDatasourceName("Doris");
        row.setDatabaseName("warehouse");
        row.setTargetTable("dim_order");
        return row;
    }
}
