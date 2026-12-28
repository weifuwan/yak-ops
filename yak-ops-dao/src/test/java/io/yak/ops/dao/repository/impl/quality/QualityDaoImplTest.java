package io.yak.ops.dao.repository.impl.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.BaseDaoTest;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.entity.QualityMonitorCompareDatasetPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.model.QualityRuleExecutionRow;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityIssueHandlingDao;
import io.yak.ops.dao.repository.quality.QualityMonitorCompareDatasetDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

class QualityDaoImplTest extends BaseDaoTest {

    @Autowired
    private QualityRuleDao qualityRuleDao;
    @Autowired
    private QualityMonitorDao qualityMonitorDao;
    @Autowired
    private QualityMonitorRuleDao qualityMonitorRuleDao;
    @Autowired
    private QualityMonitorCompareDatasetDao qualityMonitorCompareDatasetDao;
    @Autowired
    private QualityExecutionDao qualityExecutionDao;
    @Autowired
    private QualityRuleExecutionDao qualityRuleExecutionDao;
    @Autowired
    private QualityIssueHandlingDao qualityIssueHandlingDao;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ruleMonitorRelationsAndTriggersPersistWithinProjectScope() {
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS t_yak_ops_dimension_table ("
                + "id varchar(32) NOT NULL PRIMARY KEY, project_code bigint NOT NULL, "
                + "table_name varchar(500), cn_name varchar(500), remark varchar(2048), create_by varchar(100), "
                + "submit boolean, create_time timestamp, update_time timestamp)");
        jdbcTemplate.update("INSERT INTO t_yak_ops_dimension_table "
                + "(id, project_code, table_name, cn_name, submit, update_time) VALUES (?, ?, ?, ?, ?, ?)",
                "table-dao", 1001L, "dim_dao", "DAO模型", true, new java.util.Date());

        QualityRulePO rule = new QualityRulePO();
        rule.setProjectCode(1001L);
        rule.setDimensionTableId("table-dao");
        rule.setRuleName("行数规则");
        rule.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        rule.setTemplateName("表行数-固定值");
        rule.setRuleScope(DataQualityRuleScope.TABLE);
        rule.setQualityDimension(DataQualityQualityDimension.TIMELINESS);
        rule.setSeverity(DataQualitySeverity.STRONG);
        rule.setThresholdsJson("[{\"level\":\"NORMAL\",\"operator\":\"GT\",\"value\":\"0\"}]");
        rule.setThresholdSummary("表行数-固定值 >0");
        rule.setEnabled(true);
        rule.setConfigSource("DATA_QUALITY");
        rule.setOwnerName("tester");
        rule.setCreatedBy("tester");
        rule.setUpdatedBy("tester");
        rule.setCreateTime(new java.util.Date());
        rule.setUpdateTime(new java.util.Date());
        assertEquals(1, qualityRuleDao.insert(rule));
        assertNotNull(rule.getId());

        QualityRulePO otherProject = new QualityRulePO();
        otherProject.setProjectCode(1002L);
        otherProject.setDimensionTableId("table-dao");
        otherProject.setRuleName("其他项目规则");
        otherProject.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        otherProject.setTemplateName("表行数-固定值");
        otherProject.setRuleScope(DataQualityRuleScope.TABLE);
        otherProject.setQualityDimension(DataQualityQualityDimension.TIMELINESS);
        otherProject.setSeverity(DataQualitySeverity.WEAK);
        otherProject.setThresholdsJson("[]");
        otherProject.setEnabled(true);
        otherProject.setCreateTime(new java.util.Date());
        otherProject.setUpdateTime(new java.util.Date());
        qualityRuleDao.insert(otherProject);
        assertEquals(Collections.singletonMap("TABLE_ROW_COUNT_FIXED", 1L), qualityRuleDao.countByTemplateCode(1001L));
        assertTrue(qualityRuleDao.countByTemplateCode(1003L).isEmpty());

        IPage<QualityRulePO> rulePage = qualityRuleDao.queryRulePage(
                new Page<QualityRulePO>(1, 20), 1001L, "%行数%", null, null,
                "TABLE_ROW_COUNT_FIXED", "TABLE", "STRONG", "TIMELINESS", true,
                null, "table-dao", null, null, null);
        assertEquals(1, rulePage.getTotal());
        assertEquals("行数规则", rulePage.getRecords().get(0).getRuleName());
        assertEquals(0, qualityRuleDao.queryRulePage(
                new Page<QualityRulePO>(1, 20), 1001L, null, null, "%不存在%",
                null, null, null, null, null, null, null, null, null, null).getTotal());
        assertTrue(qualityRuleDao.existsRuleName(1001L, "table-dao", "行数规则", null));
        assertFalse(qualityRuleDao.existsRuleName(1001L, "table-dao", "行数规则", rule.getId()));

        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setProjectCode(1001L);
        monitor.setMonitorName("DAO监控");
        monitor.setDimensionTableId("table-dao");
        monitor.setOwnerName("owner");
        monitor.setBlockPolicyJson("[\"STRONG:RED\"]");
        monitor.setAlertPolicyJson("[\"STRONG:RED\"]");
        monitor.setWorkerGroup("default");
        monitor.setTenantCode("default");
        monitor.setTaskCode(20001L);
        monitor.setWorkflowDefinitionCode(30001L);
        monitor.setRevision(1);
        monitor.setLastCheckResult(DataQualityCheckResult.NOT_RUN);
        monitor.setCreatedBy("tester");
        monitor.setUpdatedBy("tester");
        monitor.setCreateTime(new java.util.Date());
        monitor.setUpdateTime(new java.util.Date());
        qualityMonitorDao.insert(monitor);
        assertNotNull(monitor.getId());

        QualityMonitorRulePO relation = new QualityMonitorRulePO();
        relation.setProjectCode(1001L);
        relation.setMonitorId(monitor.getId());
        relation.setRuleId(rule.getId());
        relation.setCreateTime(new java.util.Date());
        qualityMonitorRuleDao.insert(relation);
        assertEquals(1, qualityMonitorRuleDao.queryByMonitorId(monitor.getId()).size());
        assertEquals(1, qualityRuleDao.queryByMonitorId(1001L, monitor.getId()).size());
        assertEquals(1, qualityRuleDao.queryRulePage(
                new Page<QualityRulePO>(1, 20), 1001L, null, null, null,
                null, null, null, null, null, null, "table-dao", monitor.getId(), null, null).getTotal());

        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_tag (project_code, tag_name, created_by) "
                + "VALUES (?, ?, ?)", 1001L, "核心监控", "tester");
        Long tagId = jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_tag WHERE project_code = 1001 AND tag_name = '核心监控'",
                Long.class);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_rule_tag (project_code, rule_id, tag_id) "
                + "VALUES (?, ?, ?)", 1001L, rule.getId(), tagId);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_monitor_tag (project_code, monitor_id, tag_id) "
                + "VALUES (?, ?, ?)", 1001L, monitor.getId(), tagId);
        assertEquals(1, qualityRuleDao.queryRulePage(
                new Page<QualityRulePO>(1, 20), 1001L, null, null, null,
                null, null, null, null, null, null, "table-dao", null, null, tagId).getTotal());
        assertEquals(0, qualityRuleDao.queryRulePage(
                new Page<QualityRulePO>(1, 20), 1001L, null, null, null,
                null, null, null, null, null, null, "table-dao", null, null, tagId + 1000L).getTotal());

        IPage<QualityMonitorPO> monitorPage = qualityMonitorDao.queryMonitorPage(
                new Page<QualityMonitorPO>(1, 20), 1001L, "%dao%", null, null, null,
                "table-dao", tagId);
        assertEquals(1, monitorPage.getTotal());
        assertEquals("DAO监控", monitorPage.getRecords().get(0).getMonitorName());
        assertEquals("DAO监控", qualityMonitorDao.queryByName(1001L, "DAO监控", null).getMonitorName());
    }

    @Test
    void executionQueriesGuardLatestProjectionAndJoinRuleResults() {
        java.util.Date now = new java.util.Date();
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setProjectCode(1001L);
        monitor.setMonitorName("执行监控");
        monitor.setDimensionTableId("table-exec");
        monitor.setOwnerName("owner");
        monitor.setBlockPolicyJson("[]");
        monitor.setAlertPolicyJson("[]");
        monitor.setWorkerGroup("default");
        monitor.setTenantCode("default");
        monitor.setTaskCode(20002L);
        monitor.setWorkflowDefinitionCode(30002L);
        monitor.setRevision(1);
        monitor.setLastCheckResult(DataQualityCheckResult.NOT_RUN);
        monitor.setCreateTime(now);
        monitor.setUpdateTime(now);
        qualityMonitorDao.insert(monitor);

        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setProjectCode(1001L);
        execution.setExecutionNo("dq-exec-1");
        execution.setMonitorId(monitor.getId());
        execution.setMonitorName("执行监控");
        execution.setDimensionTableId("table-exec");
        execution.setPublishId("publish-1");
        execution.setDatasourceId(100);
        execution.setDatasourceName("Doris");
        execution.setDatabaseName("warehouse");
        execution.setTableName("dim_exec");
        execution.setBusinessDate(Date.valueOf(LocalDate.of(2026, 12, 22)));
        execution.setTriggerType(DataQualityTriggerType.MANUAL);
        execution.setWorkflowInstanceId(77);
        execution.setSourceTaskInstanceId(9001);
        execution.setExecutionStatus(DataQualityExecutionStatus.WAITING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setTotalRules(1);
        execution.setPassedRules(0);
        execution.setOrangeRules(0);
        execution.setRedRules(0);
        execution.setCheckFailedRules(0);
        execution.setNotRunRules(0);
        execution.setIssueDisposition(DataQualityIssueDisposition.NONE);
        execution.setOperatorName("tester");
        execution.setQueuedAt(now);
        execution.setTaskParamsSnapshot("{\"monitorId\":1}");
        execution.setCreateTime(now);
        execution.setUpdateTime(now);
        qualityExecutionDao.insert(execution);
        qualityMonitorDao.updateLastResult(monitor.getId(), 1001L, execution.getExecutionNo(),
                execution.getCheckResult(), now, now);
        IPage<QualityMonitorPO> monitors = qualityMonitorDao.queryMonitorPage(
                new Page<QualityMonitorPO>(1, 20), 1001L, null, null, null, null, "table-exec", null);
        assertEquals(1, monitors.getTotal());
        assertEquals(DataQualityTriggerType.MANUAL, monitors.getRecords().get(0).getLastTriggerType());

        assertNotNull(qualityExecutionDao.queryByExecutionNoAndProjectCode("dq-exec-1", 1001L));
        assertNotNull(qualityExecutionDao.queryBySourceTaskInstanceId(monitor.getId(), 9001, 1001L));
        assertEquals("{\"monitorId\":1}",
                qualityExecutionDao.queryTaskParamsSnapshotByExecutionNo("dq-exec-1", 1001L));
        assertTrue(qualityExecutionDao.existsActiveByMonitorId(1001L, monitor.getId()));
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_execution "
                + "(project_code, execution_no, monitor_id, monitor_name, dimension_table_id, publish_id, "
                + "datasource_id, table_name, business_date, trigger_type, workflow_instance_id, "
                + "task_instance_id, operator_name, queued_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                1001L, "dq-exec-linked", monitor.getId(), "执行监控", "table-exec", "publish-1",
                100, "dim_exec", Date.valueOf(LocalDate.of(2026, 12, 22)), "WORKFLOW_TASK",
                77, 501, "tester", now);
        QualityExecutionPO activeUnlinked =
                qualityExecutionDao.queryActiveByWorkflowInstanceIdAndProjectCode(77, 1001L);
        assertNotNull(activeUnlinked);
        assertEquals("dq-exec-1", activeUnlinked.getExecutionNo());
        assertNotNull(qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(501, 1001L));
        assertNull(qualityExecutionDao.queryActiveByWorkflowInstanceIdAndProjectCode(78, 1001L));
        assertTrue(qualityExecutionDao.markFailedIfUnlinked(
                execution.getId(), 1001L, now, 10L, "trigger failed", now));
        assertEquals(DataQualityExecutionStatus.FAILED,
                qualityExecutionDao.queryByIdAndProjectCode(execution.getId(), 1001L).getExecutionStatus());

        assertTrue(qualityMonitorDao.updateLastResult(monitor.getId(), 1001L, "dq-exec-1",
                DataQualityCheckResult.RED, now, now));
        assertFalse(qualityMonitorDao.updateLastResult(monitor.getId(), 1001L, "dq-exec-old",
                DataQualityCheckResult.PASSED, new java.util.Date(now.getTime() - 1000L), now));

        QualityRuleExecutionPO row = new QualityRuleExecutionPO();
        row.setProjectCode(1001L);
        row.setExecutionId(execution.getId());
        row.setRuleId(101L);
        row.setRuleName("行数规则");
        row.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        row.setTemplateName("表行数-固定值");
        row.setRuleScope(DataQualityRuleScope.TABLE);
        row.setQualityDimension(DataQualityQualityDimension.TIMELINESS);
        row.setSeverity(DataQualitySeverity.WEAK);
        row.setThresholdSummary("表行数-固定值 <=0 >0");
        row.setCheckResult(DataQualityCheckResult.RED);
        row.setIssueDisposition(DataQualityIssueDisposition.ALERT);
        row.setHandleStatus(DataQualityHandleStatus.UNHANDLED);
        row.setMetricValue("0行");
        row.setResultMessage("表行数-固定值 <= 0");
        row.setStartedAt(now);
        row.setFinishedAt(now);
        row.setDurationMs(8L);
        row.setCreateTime(now);
        row.setUpdateTime(now);
        qualityRuleExecutionDao.insert(row);

        IPage<QualityRuleExecutionRow> records = qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(1, 20), 1001L, 101L, monitor.getId(), null,
                null, "%行数%", null, "%dim_exec%", "TABLE_ROW_COUNT_FIXED", "TIMELINESS",
                "RED", "ALERT", "UNHANDLED", null, "WEAK", "TABLE", null, null, null);
        assertEquals(1, records.getTotal());
        QualityRuleExecutionRow record = records.getRecords().get(0);
        assertEquals("dq-exec-1", record.getExecutionNo());
        assertEquals("dim_exec", record.getTableName());
        assertEquals(DataQualityCheckResult.RED, record.getCheckResult());
        assertEquals(DataQualityIssueDisposition.ALERT, record.getIssueDisposition());
        assertEquals(DataQualityHandleStatus.UNHANDLED, record.getHandleStatus());
        assertEquals(Integer.valueOf(0), record.getHandlingCount());
        assertEquals(DataQualitySeverity.WEAK, record.getSeverity());

        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_tag (project_code, tag_name) VALUES (?, ?)",
                1001L, "规则标签");
        Long ruleTagId = jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_tag WHERE project_code = 1001 AND tag_name = '规则标签'",
                Long.class);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_rule_tag (project_code, rule_id, tag_id) "
                + "VALUES (?, ?, ?)", 1001L, 101L, ruleTagId);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_tag (project_code, tag_name) VALUES (?, ?)",
                1001L, "监控标签");
        Long monitorTagId = jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_tag WHERE project_code = 1001 AND tag_name = '监控标签'",
                Long.class);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_monitor_tag (project_code, monitor_id, tag_id) "
                + "VALUES (?, ?, ?)", 1001L, monitor.getId(), monitorTagId);
        assertEquals(1, qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(1, 20), 1001L, 101L, monitor.getId(), null,
                null, "%行数%", null, "%dim_exec%", "TABLE_ROW_COUNT_FIXED", "TIMELINESS",
                "RED", "ALERT", "UNHANDLED", null, "WEAK", "TABLE", ruleTagId, null, null).getTotal());
        assertEquals(1, qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(1, 20), 1001L, 101L, monitor.getId(), null,
                null, "%行数%", null, "%dim_exec%", "TABLE_ROW_COUNT_FIXED", "TIMELINESS",
                "RED", "ALERT", "UNHANDLED", null, "WEAK", "TABLE", monitorTagId, null, null).getTotal());
        assertEquals(0, qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(1, 20), 1001L, 101L, monitor.getId(), null,
                null, "%行数%", null, "%dim_exec%", "TABLE_ROW_COUNT_FIXED", "TIMELINESS",
                "RED", "ALERT", "UNHANDLED", null, "WEAK", "TABLE", 999999L, null, null).getTotal());

        Map<Long, Integer> unhandledCounts = qualityRuleExecutionDao.countUnhandledByExecutionIds(
                1001L, Collections.singletonList(execution.getId()));
        assertEquals(Integer.valueOf(1), unhandledCounts.get(execution.getId()));

        QualityIssueHandlingPO handling = new QualityIssueHandlingPO();
        handling.setProjectCode(1001L);
        handling.setExecutionId(execution.getId());
        handling.setRuleExecutionId(row.getId());
        handling.setRuleId(101L);
        handling.setHandlingType("COMMENT");
        handling.setContent("已确认并修复");
        handling.setHandlerName("tester");
        handling.setHandleTime(now);
        handling.setCreateTime(now);
        qualityIssueHandlingDao.insert(handling);
        assertEquals(1, qualityIssueHandlingDao.queryByExecutionId(1001L, execution.getId()).size());
        record = qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(1, 20), 1001L, 101L, monitor.getId(), null,
                null, "%行数%", null, "%dim_exec%", "TABLE_ROW_COUNT_FIXED", "TIMELINESS",
                "RED", "ALERT", "UNHANDLED", null, "WEAK", "TABLE", null, null, null)
                .getRecords().get(0);
        assertEquals(Integer.valueOf(1), record.getHandlingCount());
        assertEquals("tester", record.getLatestHandlerName());
        assertEquals("已确认并修复", record.getLatestHandlingContent());

        List<QualityRuleExecutionPO> byExecution = qualityRuleExecutionDao.queryByExecutionId(execution.getId());
        assertEquals(1, byExecution.size());
        assertEquals(DataQualityCheckResult.RED, byExecution.get(0).getCheckResult());
        assertEquals(1, qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(1, 20), 1001L, 101L, monitor.getId(), null,
                null, "%行数%", null, "%dim_exec%", "TABLE_ROW_COUNT_FIXED", "TIMELINESS",
                "RED", "ALERT", "UNHANDLED", true, "WEAK", "TABLE", null, null, null).getTotal());
        assertEquals(1, qualityExecutionDao.queryPage(new Page<QualityExecutionPO>(1, 20), 1001L,
                null, null, null, null, null, null, null, true, null, null, null).getTotal());
        assertEquals(2, qualityExecutionDao.queryPage(new Page<QualityExecutionPO>(1, 20), 1001L,
                null, null, null, null, null, null, null, null, monitorTagId, null, null).getTotal());
        qualityRuleExecutionDao.deleteByExecutionId(execution.getId());
        assertEquals(Collections.emptyList(), qualityRuleExecutionDao.queryByExecutionId(execution.getId()));
    }

    @Test
    void compareDatasetsPersistAndDeleteWithinProject() {
        QualityMonitorCompareDatasetPO dataset = new QualityMonitorCompareDatasetPO();
        dataset.setProjectCode(1001L);
        dataset.setMonitorId(88001L);
        dataset.setCompareName("上期结果");
        dataset.setDimensionTableId("table-compare");
        dataset.setFilterCondition("stat_date = '${bizdate-1}'");
        dataset.setCreatedBy("tester");
        dataset.setUpdatedBy("tester");
        dataset.setCreateTime(new java.util.Date());
        dataset.setUpdateTime(new java.util.Date());
        assertEquals(1, qualityMonitorCompareDatasetDao.insert(dataset));
        assertNotNull(dataset.getId());

        List<QualityMonitorCompareDatasetPO> rows =
                qualityMonitorCompareDatasetDao.queryByMonitorId(1001L, 88001L);
        assertEquals(1, rows.size());
        assertEquals("上期结果", rows.get(0).getCompareName());
        assertEquals("table-compare", rows.get(0).getDimensionTableId());
        assertEquals("stat_date = '${bizdate-1}'", rows.get(0).getFilterCondition());
        assertEquals(Collections.emptyList(),
                qualityMonitorCompareDatasetDao.queryByMonitorId(1002L, 88001L));
        assertEquals(1,
                qualityMonitorCompareDatasetDao.queryByMonitorIds(1001L, Collections.singletonList(88001L)).size());
        assertEquals(1, qualityMonitorCompareDatasetDao.deleteByMonitorId(1001L, 88001L));
        assertEquals(Collections.emptyList(),
                qualityMonitorCompareDatasetDao.queryByMonitorId(1001L, 88001L));
    }

    @Test
    void queriesRecentMetricValuesForBaselineResolution() {
        java.util.Date now = new java.util.Date();
        long ruleId = 77001L;
        insertExecutionWithMetric("dq-baseline-1", 1001L, ruleId,
                LocalDate.of(2026, 12, 20), DataQualityExecutionStatus.SUCCESS,
                DataQualityCheckResult.PASSED, "10", "10行", new java.util.Date(now.getTime() - 1000L));
        insertExecutionWithMetric("dq-baseline-2", 1001L, ruleId,
                LocalDate.of(2026, 12, 20), DataQualityExecutionStatus.SUCCESS,
                DataQualityCheckResult.RED, null, "20行", new java.util.Date(now.getTime() - 2000L));
        insertExecutionWithMetric("dq-baseline-3", 1001L, ruleId,
                LocalDate.of(2026, 12, 21), DataQualityExecutionStatus.SUCCESS,
                DataQualityCheckResult.PASSED, "99", "99行", now);
        insertExecutionWithMetric("dq-baseline-4", 1001L, ruleId,
                LocalDate.of(2026, 12, 20), DataQualityExecutionStatus.WAITING,
                DataQualityCheckResult.PASSED, "98", "98行", now);
        insertExecutionWithMetric("dq-baseline-5", 1001L, ruleId,
                LocalDate.of(2026, 12, 20), DataQualityExecutionStatus.FAILED,
                DataQualityCheckResult.NOT_RUN, "97", "97行", now);
        insertExecutionWithMetric("dq-baseline-6", 1001L, 77002L,
                LocalDate.of(2026, 12, 20), DataQualityExecutionStatus.SUCCESS,
                DataQualityCheckResult.PASSED, "96", "96行", now);

        List<String> values = qualityRuleExecutionDao.queryRecentMetricValues(
                1001L, ruleId, Date.valueOf(LocalDate.of(2026, 12, 20)), 50);
        assertEquals(List.of("10", "20行"), values);
        assertEquals(Collections.emptyList(), qualityRuleExecutionDao.queryRecentMetricValues(
                1002L, ruleId, Date.valueOf(LocalDate.of(2026, 12, 20)), 50));
    }

    private void insertExecutionWithMetric(String executionNo, long projectCode, long ruleId,
                                           LocalDate businessDate, DataQualityExecutionStatus status,
                                           DataQualityCheckResult checkResult, String rawMetricValue,
                                           String metricValue, java.util.Date finishedAt) {
        java.util.Date now = new java.util.Date();
        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setProjectCode(projectCode);
        execution.setExecutionNo(executionNo);
        execution.setMonitorId(99001L);
        execution.setMonitorName("基线监控");
        execution.setDimensionTableId("table-baseline");
        execution.setPublishId("publish-baseline");
        execution.setDatasourceId(100);
        execution.setDatasourceName("Doris");
        execution.setDatabaseName("warehouse");
        execution.setTableName("dim_baseline");
        execution.setBusinessDate(Date.valueOf(businessDate));
        execution.setTriggerType(DataQualityTriggerType.MANUAL);
        execution.setExecutionStatus(status);
        execution.setCheckResult(checkResult);
        execution.setTotalRules(1);
        execution.setPassedRules(0);
        execution.setOrangeRules(0);
        execution.setRedRules(0);
        execution.setCheckFailedRules(0);
        execution.setNotRunRules(0);
        execution.setIssueDisposition(DataQualityIssueDisposition.NONE);
        execution.setOperatorName("tester");
        execution.setQueuedAt(now);
        execution.setCreateTime(now);
        execution.setUpdateTime(now);
        qualityExecutionDao.insert(execution);

        QualityRuleExecutionPO row = new QualityRuleExecutionPO();
        row.setProjectCode(projectCode);
        row.setExecutionId(execution.getId());
        row.setRuleId(ruleId);
        row.setRuleName("基线规则");
        row.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        row.setTemplateName("表行数-固定值");
        row.setRuleScope(DataQualityRuleScope.TABLE);
        row.setQualityDimension(DataQualityQualityDimension.TIMELINESS);
        row.setSeverity(DataQualitySeverity.WEAK);
        row.setCheckResult(checkResult);
        row.setIssueDisposition(DataQualityIssueDisposition.NONE);
        row.setHandleStatus(DataQualityHandleStatus.NONE);
        row.setMetricValue(metricValue);
        row.setRawMetricValue(rawMetricValue);
        row.setFinishedAt(finishedAt);
        row.setCreateTime(now);
        row.setUpdateTime(now);
        qualityRuleExecutionDao.insert(row);
    }
}
