package io.yak.ops.dao.repository.impl.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.dao.BaseDaoTest;
import io.yak.ops.dao.model.QualityConfigGapRow;
import io.yak.ops.dao.model.QualityConfigSummaryRow;
import io.yak.ops.dao.model.QualityDimensionStatRow;
import io.yak.ops.dao.model.QualityExecutionTrendRow;
import io.yak.ops.dao.model.QualityOverviewSummaryRow;
import io.yak.ops.dao.model.QualityProblemOwnerRow;
import io.yak.ops.dao.model.QualityProblemRuleRow;
import io.yak.ops.dao.model.QualityProblemTableRow;
import io.yak.ops.dao.model.QualityTrendRow;
import io.yak.ops.dao.repository.quality.QualityAnalyticsDao;
import io.yak.ops.spi.enums.DbType;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class QualityAnalyticsDaoImplTest extends BaseDaoTest {

    private static final long PROJECT_CODE = 2101L;

    @Autowired
    private QualityAnalyticsDao qualityAnalyticsDao;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepareData() {
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS t_yak_ops_dimension_table ("
                + "id varchar(32) NOT NULL PRIMARY KEY, project_code bigint NOT NULL, "
                + "table_name varchar(500), cn_name varchar(500), remark varchar(2048), create_by varchar(100), "
                + "submit boolean, create_time timestamp, update_time timestamp)");
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS t_yak_ops_dimension_table_publish ("
                + "id varchar(32) NOT NULL PRIMARY KEY, project_code bigint NOT NULL, table_id varchar(32) NOT NULL, "
                + "version_id varchar(32), version_number integer, datasource_id integer NOT NULL, "
                + "datasource_name varchar(255), table_model varchar(32), publish_mode varchar(32), "
                + "publish_remark text, key_fields text, target_database varchar(255) NOT NULL, "
                + "target_table varchar(255) NOT NULL, ddl_content text, ddl_hash varchar(64), "
                + "physical_config text, physical_schema text, status varchar(32) NOT NULL, "
                + "error_message text, execution_duration_ms bigint, started_at timestamp, finished_at timestamp, "
                + "create_by varchar(100), create_time timestamp, update_by varchar(100), update_time timestamp)");

        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_rule_execution WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_execution WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_monitor_rule WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_monitor WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_rule WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_dimension_table_publish WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_dimension_table WHERE project_code = ?", PROJECT_CODE);
        jdbcTemplate.update("DELETE FROM t_yak_ops_alertgroup WHERE id = 9005");
        jdbcTemplate.update("INSERT INTO t_yak_ops_alertgroup (id, alert_instance_ids, group_name) "
                + "VALUES (?, ?, ?)", 9005, "1", "analytics-alert-group");

        jdbcTemplate.update("INSERT INTO t_yak_ops_datasource "
                + "(id, project_code, name, type, user_id, connection_params, create_time) "
                + "VALUES (100, ?, 'Doris', ?, 1, '{}', CURRENT_TIMESTAMP)",
                PROJECT_CODE, DbType.DORIS.getCode());
        insertTable("a-table", "dim_order", "订单模型", "alice", true);
        insertTable("b-table", "dim_user", "用户模型", "bob", true);
        insertTable("c-table", "dim_empty", "未配置模型", "carol", true);
        insertTable("d-table", "dim_manual", "仅手动模型", "dave", true);
        insertTable("e-table", "dim_unmonitored", "未配置监控模型", "erin", true);
        insertTable("hidden-table", "dim_hidden", "未提交模型", "alice", false);
        insertPublish("pub-a", "a-table", "dim_order");
        insertPublish("pub-b", "b-table", "dim_user");
        insertPublish("pub-c", "c-table", "dim_empty");
        insertPublish("pub-d", "d-table", "dim_manual");
        insertPublish("pub-e", "e-table", "dim_unmonitored");
        insertPublish("pub-hidden", "hidden-table", "dim_hidden");

        long ruleA1 = insertRule("a-table", "规则A1", "COMPLETENESS", "STRONG", true, "alice");
        long ruleA2 = insertRule("a-table", "规则A2", "UNIQUENESS", "WEAK", true, "bob");
        long ruleB = insertRule("b-table", "规则B", "TIMELINESS", "WEAK", false, "carol");
        long ruleD = insertRule("d-table", "规则D", "ACCURACY", "WEAK", true, "dave");
        insertRule("e-table", "规则E", "VALIDITY", "WEAK", true, "erin");

        long monitorA = insertMonitor("监控A", "a-table", "[\"STRONG:RED\"]", 9005);
        long monitorB = insertMonitor("监控B", "b-table", "[\"STRONG:RED\"]", null);
        long monitorD = insertMonitor("监控D", "d-table", "[\"STRONG:RED\"]", null);
        insertMonitorRule(monitorA, ruleA1);
        insertMonitorRule(monitorA, ruleA2);
        insertMonitorRule(monitorB, ruleB);
        insertMonitorRule(monitorD, ruleD);

        LocalDate day1 = LocalDate.of(2026, 12, 20);
        LocalDate day2 = LocalDate.of(2026, 12, 21);
        long exec1 = insertExecution("exec-1", monitorA, "监控A", "a-table", "dim_order", day1,
                "SUCCESS", "FAILED");
        long exec2 = insertExecution("exec-2", monitorA, "监控A", "a-table", "dim_order", day2,
                "SUCCESS", "RED");
        long exec3 = insertExecution("exec-3", monitorB, "监控B", "b-table", "dim_user", day2,
                "FAILED", "CHECK_FAILED");
        insertRuleExecution(exec1, ruleA1, "规则A1", "COMPLETENESS", "STRONG", "RED", "ALERT", null);
        insertRuleExecution(exec1, ruleA2, "规则A2", "UNIQUENESS", "WEAK", "PASSED", "NONE", "bob");
        insertRuleExecution(exec2, ruleA1, "规则A1", "COMPLETENESS", "STRONG", "PASSED", "NONE", null);
        insertRuleExecution(exec2, ruleA2, "规则A2", "UNIQUENESS", "WEAK", "RED", "BLOCK_AND_ALERT", "bob");
        insertRuleExecution(exec3, ruleB, "规则B", "TIMELINESS", "WEAK", "CHECK_FAILED", "ALERT", "carol");
    }

    @Test
    void aggregatesLatestRuleResultsAndTrendAcrossWindow() {
        LocalDate start = LocalDate.of(2026, 12, 20);
        LocalDate end = LocalDate.of(2026, 12, 21);
        QualityOverviewSummaryRow summary = qualityAnalyticsDao.queryOverviewSummary(
                PROJECT_CODE, 100, null, start, end);

        assertNotNull(summary);
        assertEquals(2L, summary.getCheckedTableCount());
        assertEquals(2L, summary.getProblemTableCount());
        assertEquals(0L, summary.getStrongProblemTableCount());
        assertEquals(2L, summary.getWeakProblemTableCount());
        assertEquals(3L, summary.getDetectedRuleCount());
        assertEquals(1L, summary.getPassedRuleCount());
        assertEquals(1L, summary.getRedRuleCount());
        assertEquals(1L, summary.getCheckFailedRuleCount());
        assertEquals(0L, summary.getStrongRedRuleCount());
        assertEquals(0L, summary.getStrongCheckFailedRuleCount());
        assertEquals(1L, summary.getWeakRedRuleCount());
        assertEquals(1L, summary.getWeakCheckFailedRuleCount());

        List<QualityDimensionStatRow> dimensions = qualityAnalyticsDao.queryDimensionStats(
                PROJECT_CODE, 100, null, start, end);
        assertEquals(3, dimensions.size());
        QualityDimensionStatRow completeness = dimensions.stream()
                .filter(item -> "COMPLETENESS".equals(item.getQualityDimension())).findFirst().orElseThrow();
        assertEquals(1L, completeness.getPassedCount());

        List<QualityExecutionTrendRow> executions = qualityAnalyticsDao.queryExecutionTrendStats(
                PROJECT_CODE, 100, "a-table", end, end);
        assertEquals(1, executions.size());
        assertEquals("SUCCESS", executions.get(0).getExecutionStatus().name());
        assertEquals(1L, executions.get(0).getExecutionCount());
        assertTrue(qualityAnalyticsDao.queryExecutionTrendStats(PROJECT_CODE, 999, null, start, end).isEmpty());

        List<QualityTrendRow> trend = qualityAnalyticsDao.queryTrendStats(
                PROJECT_CODE, 100, null, start, end);
        assertEquals(2, trend.size());
        assertEquals(2L, trend.get(0).getTotalCount());
        assertEquals(1L, trend.get(0).getPassedCount());
        assertEquals(1L, trend.get(0).getRedCount());
        assertEquals(3L, trend.get(1).getTotalCount());
        assertEquals(1L, trend.get(1).getPassedCount());
        assertEquals(1L, trend.get(1).getRedCount());
        assertEquals(1L, trend.get(1).getCheckFailedCount());

        assertEquals(0L, qualityAnalyticsDao.queryOverviewSummary(
                PROJECT_CODE, 999, null, start, end).getCheckedTableCount());
        QualityOverviewSummaryRow tableB = qualityAnalyticsDao.queryOverviewSummary(
                PROJECT_CODE, 100, "b-table", start, end);
        assertEquals(1L, tableB.getCheckedTableCount());
        assertEquals(1L, tableB.getCheckFailedRuleCount());
    }

    @Test
    void tableReportUsesLatestFieldResultAndPreservesDailyDimensionHistory() {
        LocalDate start = LocalDate.of(2026, 12, 20);
        LocalDate end = start.plusDays(1);
        jdbcTemplate.update("UPDATE t_yak_ops_quality_rule_execution SET rule_scope = 'COLUMN', "
                + "field_name = 'order_id' WHERE project_code = ? AND quality_dimension != 'UNIQUENESS'",
                PROJECT_CODE);
        List<QualityDimensionStatRow> fields = qualityAnalyticsDao.queryFieldStats(
                PROJECT_CODE, null, "a-table", start, end);
        assertEquals(1, fields.size());
        assertEquals("order_id", fields.get(0).getFieldName());
        assertEquals("COMPLETENESS", fields.get(0).getQualityDimension());
        assertEquals(1L, fields.get(0).getDetectedCount());
        assertEquals(1L, fields.get(0).getPassedCount());
        List<QualityTrendRow> trend = qualityAnalyticsDao.queryDimensionTrend(
                PROJECT_CODE, null, "a-table", start, end);
        assertEquals(4, trend.size());
        assertEquals("COMPLETENESS", trend.get(0).getQualityDimension());
        assertEquals(0L, trend.get(0).getPassedCount());
        assertEquals(1L, trend.get(2).getPassedCount());
        assertTrue(qualityAnalyticsDao.queryFieldStats(PROJECT_CODE, 999, "a-table", start, end).isEmpty());
    }

    @Test
    void aggregatesTopProblemTablesAndOwners() {
        LocalDate start = LocalDate.of(2026, 12, 20);
        LocalDate end = LocalDate.of(2026, 12, 21);
        List<QualityProblemTableRow> tables = qualityAnalyticsDao.queryTopProblemTables(
                PROJECT_CODE, 100, null, start, end, 10);
        assertEquals(2, tables.size());
        assertEquals("a-table", tables.get(0).getDimensionTableId());
        assertEquals(1L, tables.get(0).getProblemRuleCount());

        List<QualityProblemOwnerRow> owners = qualityAnalyticsDao.queryTopProblemOwners(
                PROJECT_CODE, 100, null, start, end, 10);
        assertEquals(2, owners.size());
        assertEquals("bob", owners.get(0).getOwnerName());
        assertEquals(1L, owners.get(0).getBlockRuleCount());
        assertEquals(1L, owners.get(0).getProblemTableCount());
        assertEquals("carol", owners.get(1).getOwnerName());

        List<QualityProblemRuleRow> problemRules = qualityAnalyticsDao.queryProblemRules(
                PROJECT_CODE, 100, null, start, end, 10);
        assertEquals(2, problemRules.size());
        assertEquals("RED", problemRules.get(0).getCheckResult().name());
        assertEquals("bob", problemRules.get(0).getOwnerName());
        assertEquals("CHECK_FAILED", problemRules.get(1).getCheckResult().name());
        assertEquals(1, qualityAnalyticsDao.queryProblemRules(
                PROJECT_CODE, 100, "b-table", start, end, 10).size());
    }

    @Test
    void aggregatesConfigurationCoverageAndGaps() {
        QualityConfigSummaryRow summary = qualityAnalyticsDao.queryConfigSummary(PROJECT_CODE, 100);
        assertEquals(5L, summary.getPublishedTableCount());
        assertEquals(4L, summary.getConfiguredTableCount());
        assertEquals(1L, summary.getUnenabledRuleTableCount());
        assertEquals(1L, summary.getMonitorMissingTableCount());
        assertEquals(Long.valueOf(2L), qualityAnalyticsDao.countAlertMissingMonitors(PROJECT_CODE, 100));

        List<QualityConfigGapRow> gaps = qualityAnalyticsDao.queryConfigGapTables(PROJECT_CODE, 100, 10);
        assertEquals(4, gaps.size());
        QualityConfigGapRow empty = gaps.stream()
                .filter(item -> "c-table".equals(item.getDimensionTableId())).findFirst().orElseThrow();
        assertEquals(0L, empty.getRuleCount());
        QualityConfigGapRow manual = gaps.stream()
                .filter(item -> "d-table".equals(item.getDimensionTableId())).findFirst().orElseThrow();
        assertEquals(0, manual.getMonitorMissing().intValue());
        assertTrue(manual.getAlertMissingMonitorCount() >= 1L);
        QualityConfigGapRow unmonitored = gaps.stream()
                .filter(item -> "e-table".equals(item.getDimensionTableId())).findFirst().orElseThrow();
        assertEquals(1, unmonitored.getMonitorMissing().intValue());
        assertTrue(gaps.stream().noneMatch(item -> "a-table".equals(item.getDimensionTableId())));
    }

    private void insertTable(String id, String tableName, String cnName, String owner, boolean submit) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbcTemplate.update("INSERT INTO t_yak_ops_dimension_table "
                + "(id, project_code, table_name, cn_name, remark, create_by, submit, create_time, update_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, PROJECT_CODE, tableName, cnName, "remark", owner, submit, now, now);
    }

    private void insertPublish(String id, String tableId, String targetTable) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_dimension_table_publish "
                + "(id, project_code, table_id, version_number, datasource_id, datasource_name, "
                + "target_database, target_table, status, create_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, PROJECT_CODE, tableId, 1, 100, "Doris", "warehouse", targetTable, "SUCCESS",
                new Timestamp(System.currentTimeMillis()));
    }

    private long insertRule(String tableId, String name, String dimension, String severity,
                            boolean enabled, String owner) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_rule "
                + "(project_code, dimension_table_id, rule_name, template_code, template_name, rule_scope, "
                + "quality_dimension, severity, thresholds_json, threshold_summary, enabled, owner_name) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                PROJECT_CODE, tableId, name, "TABLE_ROW_COUNT_FIXED", "表行数-固定值", "TABLE",
                dimension, severity, "[]", "阈值", enabled, owner);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_rule WHERE project_code = ? AND rule_name = ?",
                Long.class, PROJECT_CODE, name);
    }

    private long insertMonitor(String name, String tableId,
                               String alertPolicy, Integer alertGroupId) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_monitor "
                + "(project_code, monitor_name, dimension_table_id, owner_name, "
                + "block_policy_json, alert_policy_json, alert_group_id, task_code, workflow_definition_code) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                PROJECT_CODE, name, tableId, "owner", "[]", alertPolicy, alertGroupId,
                System.nanoTime(), System.nanoTime());
        return jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_monitor WHERE project_code = ? AND monitor_name = ?",
                Long.class, PROJECT_CODE, name);
    }

    private void insertMonitorRule(long monitorId, long ruleId) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_monitor_rule (project_code, monitor_id, rule_id) "
                + "VALUES (?, ?, ?)", PROJECT_CODE, monitorId, ruleId);
    }

    private long insertExecution(String executionNo, long monitorId, String monitorName, String tableId,
                                 String tableName, LocalDate businessDate, String status, String result) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_execution "
                + "(project_code, execution_no, monitor_id, monitor_name, dimension_table_id, publish_id, "
                + "datasource_id, datasource_name, database_name, table_name, table_cn_name, business_date, "
                + "trigger_type, execution_status, check_result, total_rules, operator_name, queued_at, "
                + "started_at, finished_at, create_time, update_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                PROJECT_CODE, executionNo, monitorId, monitorName, tableId, "publish-" + tableId,
                100, "Doris", "warehouse", tableName, tableName + "中文", java.sql.Date.valueOf(businessDate),
                "MANUAL", status, result, 1, "tester", now, now, now, now, now);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_execution WHERE project_code = ? AND execution_no = ?",
                Long.class, PROJECT_CODE, executionNo);
    }

    private void insertRuleExecution(long executionId, long ruleId, String ruleName, String dimension,
                                     String severity, String checkResult, String disposition, String owner) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_rule_execution "
                + "(project_code, execution_id, rule_id, rule_name, template_code, template_name, rule_scope, "
                + "quality_dimension, severity, owner_name, thresholds_json, threshold_summary, check_result, "
                + "issue_disposition, handle_status, create_time, update_time, finished_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                PROJECT_CODE, executionId, ruleId, ruleName, "TABLE_ROW_COUNT_FIXED", "表行数-固定值",
                "TABLE", dimension, severity, owner, "[]", "阈值", checkResult, disposition,
                "UNHANDLED", now, now, now);
    }
}
