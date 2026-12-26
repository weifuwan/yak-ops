package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityThresholdLevel;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.extract.master.transportor.DataQualityRuleResultReport;
import io.yak.ops.plugin.task.api.TaskConstants;
import io.yak.ops.plugin.task.api.TaskException;
import io.yak.ops.plugin.task.api.TaskExecutionContext;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DataQualityTaskTest {

    @Test
    void executesTemplatesAndReportsGradedResults() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityReportSink sink = request -> {
            reports.add(request);
            return DataQualityReportAck.accepted("ACCEPTED");
        };
        DataQualityTask task = new DataQualityTask(contextWithAllTemplates(), (parameters, ctx) -> openH2(), sink);
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        assertEquals(2, reports.size());
        assertEquals("START", reports.get(0).getReportType());
        DataQualityReportRequest finalReport = reports.get(1);
        assertEquals("FINAL", finalReport.getReportType());
        assertEquals("exec-manual-1", finalReport.getExecutionNo());
        assertEquals(6, finalReport.getRules().size());

        assertEquals(DataQualityCheckResult.PASSED.name(), finalReport.getRules().get(0).getCheckResult());
        assertEquals("3行", finalReport.getRules().get(0).getMetricValue());
        assertEquals("表行数-固定值 > 0", finalReport.getRules().get(0).getResultMessage());

        assertEquals(DataQualityCheckResult.RED.name(), finalReport.getRules().get(1).getCheckResult());
        assertEquals("1条", finalReport.getRules().get(1).getMetricValue());
        assertEquals("空值行数-固定值 > 0", finalReport.getRules().get(1).getResultMessage());

        assertEquals(DataQualityCheckResult.RED.name(), finalReport.getRules().get(2).getCheckResult());
        assertEquals("1条", finalReport.getRules().get(2).getMetricValue());

        assertEquals(DataQualityCheckResult.RED.name(), finalReport.getRules().get(3).getCheckResult());
        assertEquals("1条", finalReport.getRules().get(3).getMetricValue());

        assertEquals(DataQualityCheckResult.RED.name(), finalReport.getRules().get(4).getCheckResult());
        assertEquals("1条", finalReport.getRules().get(4).getMetricValue());

        assertEquals(DataQualityCheckResult.PASSED.name(), finalReport.getRules().get(5).getCheckResult());
        assertEquals("2", finalReport.getRules().get(5).getMetricValue());
    }

    @Test
    void reportsCheckFailedWhenSqlFailsWithoutFailingFinalDelivery() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityTask task = new DataQualityTask(context("CUSTOM_SQL", "MYSQL"), (parameters, ctx) -> openH2(),
                request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityReportRequest finalReport = reports.get(1);
        assertEquals(DataQualityCheckResult.CHECK_FAILED.name(),
                finalReport.getRules().get(0).getCheckResult());
        assertNotNull(finalReport.getRules().get(0).getErrorMessage());
    }

    @Test
    void marksRulesCheckFailedWhenDatasourceConnectionFails() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityTask task = new DataQualityTask(context("TABLE_ROW_COUNT_FIXED", "MYSQL"),
                (parameters, ctx) -> {
                    throw new IllegalStateException("connection refused");
                }, request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityReportRequest finalReport = reports.get(1);
        assertEquals("connection refused", finalReport.getWorkerErrorMessage());
        assertEquals(DataQualityCheckResult.CHECK_FAILED.name(),
                finalReport.getRules().get(0).getCheckResult());
        assertEquals("connection refused", finalReport.getRules().get(0).getErrorMessage());
    }

    @Test
    void executesDateVariableScopeUsingBusinessDate() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        parameters.setBusinessDate("2026-12-21");
        parameters.setWhereClause("stat_date = '${bizdate:yyyy-MM-dd}'");
        parameters.setRules(Collections.singletonList(rule(1L, "TABLE_ROW_COUNT_FIXED", null, null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "1"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "1"))));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-date-1"),
                (value, ctx) -> openH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityRuleResultReport result = reports.get(1).getRules().get(0);
        assertEquals(DataQualityCheckResult.PASSED.name(), result.getCheckResult());
        assertEquals("2行", result.getMetricValue());
        assertNotNull(result.getExecutedSql());
        assertTrue(result.getExecutedSql().contains("stat_date = '2026-12-21'"));
    }

    @Test
    void initRejectsReferenceOnlyWorkflowTaskParams() {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        context.setProjectCode(1001L);
        context.setTaskType(TaskConstants.TASK_TYPE_DATA_QUALITY);
        context.setTaskParams("{\"monitorId\":1}");
        DataQualityTask task = new DataQualityTask(context, (parameters, ctx) -> openH2(),
                request -> DataQualityReportAck.accepted("ACCEPTED"));
        assertThrows(TaskException.class, task::init);
    }

    @Test
    void executesRegexAndFreshnessTemplatesOnH2() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        parameters.setTable("dim_extra");
        Map<String, Object> regexParams = new HashMap<>();
        regexParams.put("pattern", "^[A-Z]+$");
        parameters.setRules(Arrays.asList(
                rule(1L, "COLUMN_REGEX_CHECK", "status", regexParams,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")),
                rule(2L, "COLUMN_FRESHNESS_MINUTES", "updated_at", null,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "1440"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "1440"))));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-extra-1"),
                (value, ctx) -> openExtraH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityReportRequest finalReport = reports.get(1);
        DataQualityRuleResultReport regexResult = finalReport.getRules().get(0);
        assertEquals(DataQualityCheckResult.RED.name(), regexResult.getCheckResult());
        assertEquals("1条", regexResult.getMetricValue());
        assertTrue(regexResult.getExecutedSql().contains("NOT REGEXP '^[A-Z]+$'"));
        DataQualityRuleResultReport freshnessResult = finalReport.getRules().get(1);
        assertEquals(DataQualityCheckResult.PASSED.name(), freshnessResult.getCheckResult());
        assertTrue(freshnessResult.getExecutedSql().contains("DATEDIFF('MINUTE'"));
        assertNotNull(freshnessResult.getMetricValue());
        assertTrue(freshnessResult.getMetricValue().endsWith("分钟"));
    }

    @Test
    void reportsCheckFailedWhenFreshnessFieldIsEmpty() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        parameters.setTable("dim_empty_fresh");
        parameters.setRules(Collections.singletonList(
                rule(1L, "COLUMN_FRESHNESS_MINUTES", "updated_at", null,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "1440"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "1440"))));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-empty-fresh-1"),
                (value, ctx) -> openEmptyFreshnessH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityRuleResultReport result = reports.get(1).getRules().get(0);
        assertEquals(DataQualityCheckResult.CHECK_FAILED.name(), result.getCheckResult());
        assertNotNull(result.getErrorMessage());
        assertTrue(result.getErrorMessage().contains("空"));
    }

    @Test
    void executesCompareTemplatesOnH2AndReportsEvidence() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        DataQualityParameters.CompareDataset dataset = new DataQualityParameters.CompareDataset();
        dataset.setCompareName("prev");
        dataset.setTable("dim_order_prev");
        dataset.setFilterCondition("status = 'PAID'");
        parameters.setCompareDatasets(Collections.singletonList(dataset));
        Map<String, Object> params = new HashMap<>();
        params.put("compareDatasetName", "prev");
        parameters.setRules(Arrays.asList(
                rule(1L, "TABLE_ROW_COUNT_COMPARE_DIFF", null, params,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")),
                rule(2L, "TABLE_ROW_COUNT_COMPARE_RATIO", null, params,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0.4"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0.4"))));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-compare-1"),
                (value, ctx) -> openCompareH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityRuleResultReport diff = reports.get(1).getRules().get(0);
        assertEquals(DataQualityCheckResult.RED.name(), diff.getCheckResult());
        assertEquals("1", diff.getMetricValue());
        assertEquals("3", diff.getRawMetricValue());
        assertEquals("2", diff.getCompareMetricValue());
        assertNotNull(diff.getExecutedSql());
        assertTrue(diff.getExecutedSql().contains("dim_order"));
        assertTrue(diff.getCompareSql().contains("dim_order_prev"));
        assertTrue(diff.getCompareSql().contains("status = 'PAID'"));

        DataQualityRuleResultReport ratio = reports.get(1).getRules().get(1);
        assertEquals(DataQualityCheckResult.RED.name(), ratio.getCheckResult());
        assertEquals("0.5", ratio.getMetricValue());
        assertEquals("3", ratio.getRawMetricValue());
        assertEquals("2", ratio.getCompareMetricValue());
    }

    @Test
    void failsCompareRatioWhenDatasetIsEmptyAndContinuesOtherRules() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        DataQualityParameters.CompareDataset dataset = new DataQualityParameters.CompareDataset();
        dataset.setCompareName("empty");
        dataset.setTable("dim_order_prev");
        dataset.setFilterCondition("status = 'NOPE'");
        parameters.setCompareDatasets(Collections.singletonList(dataset));
        Map<String, Object> params = new HashMap<>();
        params.put("compareDatasetName", "empty");
        parameters.setRules(Arrays.asList(
                rule(1L, "TABLE_ROW_COUNT_COMPARE_RATIO", null, params,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0.4"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0.4")),
                rule(2L, "TABLE_ROW_COUNT_FIXED", null, null,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"))));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-compare-empty-1"),
                (value, ctx) -> openCompareH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityRuleResultReport failed = reports.get(1).getRules().get(0);
        assertEquals(DataQualityCheckResult.CHECK_FAILED.name(), failed.getCheckResult());
        assertTrue(failed.getErrorMessage().contains("对比数据集行数为 0"));
        assertEquals("3", failed.getRawMetricValue());
        assertEquals("0", failed.getCompareMetricValue());
        assertEquals(DataQualityCheckResult.PASSED.name(), reports.get(1).getRules().get(1).getCheckResult());
    }

    @Test
    void executesPeriodicDiffAndRatioRulesOnH2() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        DataQualityParameters.Rule diff = rule(1L, "TABLE_ROW_COUNT_FIXED", null, null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"));
        diff.setCompareMode("PERIOD_DIFF");
        diff.setBaselineDays(1);
        diff.setBaselineValue("1");
        diff.setBaselineDate("2026-12-20");
        diff.setBaselineMissing(false);
        DataQualityParameters.Rule ratio = rule(2L, "TABLE_ROW_COUNT_FIXED", null, null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0.4"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0.4"));
        ratio.setCompareMode("PERIOD_RATIO");
        ratio.setBaselineDays(1);
        ratio.setBaselineValue("2");
        ratio.setBaselineDate("2026-12-20");
        ratio.setBaselineMissing(false);
        parameters.setRules(Arrays.asList(diff, ratio));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-period-1"),
                (value, ctx) -> openH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityRuleResultReport diffResult = reports.get(1).getRules().get(0);
        assertEquals(DataQualityCheckResult.PASSED.name(), diffResult.getCheckResult());
        assertEquals("2行", diffResult.getMetricValue());
        assertEquals("3", diffResult.getRawMetricValue());
        assertEquals("1", diffResult.getBaselineValue());
        assertEquals("2026-12-20", diffResult.getBaselineDate());
        assertEquals(Boolean.FALSE, diffResult.getBaselineMissing());
        assertTrue(diffResult.getResultMessage().contains("基准日期：2026-12-20"));
        assertTrue(diffResult.getResultMessage().contains("基准值：1"));
        DataQualityRuleResultReport ratioResult = reports.get(1).getRules().get(1);
        assertEquals(DataQualityCheckResult.RED.name(), ratioResult.getCheckResult());
        assertEquals("0.5", ratioResult.getMetricValue());
        assertEquals("3", ratioResult.getRawMetricValue());
        assertEquals("2", ratioResult.getBaselineValue());
    }

    @Test
    void failsPeriodicRulesWhenBaselineIsMissingOrZero() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        DataQualityParameters.Rule missing = rule(1L, "TABLE_ROW_COUNT_FIXED", null, null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"));
        missing.setCompareMode("PERIOD_DIFF");
        missing.setBaselineDate("2026-12-20");
        missing.setBaselineMissing(true);
        DataQualityParameters.Rule zero = rule(2L, "TABLE_ROW_COUNT_FIXED", null, null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0.4"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0.4"));
        zero.setCompareMode("PERIOD_RATIO");
        zero.setBaselineDate("2026-12-20");
        zero.setBaselineValue("0");
        zero.setBaselineMissing(false);
        parameters.setRules(Arrays.asList(missing, zero));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-period-missing-1"),
                (value, ctx) -> openH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        DataQualityRuleResultReport missingResult = reports.get(1).getRules().get(0);
        assertEquals(DataQualityCheckResult.CHECK_FAILED.name(), missingResult.getCheckResult());
        assertTrue(missingResult.getErrorMessage().contains("缺少基准数据"));
        assertTrue(missingResult.getErrorMessage().contains("2026-12-20"));
        assertEquals(Boolean.TRUE, missingResult.getBaselineMissing());
        assertEquals("3", missingResult.getRawMetricValue());
        DataQualityRuleResultReport zeroResult = reports.get(1).getRules().get(1);
        assertEquals(DataQualityCheckResult.CHECK_FAILED.name(), zeroResult.getCheckResult());
        assertTrue(zeroResult.getErrorMessage().contains("基准值为 0"));
        assertEquals("0", zeroResult.getBaselineValue());
        assertEquals("2026-12-20", zeroResult.getBaselineDate());
    }

    @Test
    void failsTaskAfterReportingFinalWhenBlockingPolicyMatches() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters parameters = baseParameters();
        parameters.setEnforceBlocking(true);
        parameters.setBlockPolicy(Collections.singletonList("STRONG:RED"));
        DataQualityParameters.Rule rule = rule(1L, "COLUMN_NULL_COUNT_FIXED", "nullable_col", null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0"));
        rule.setSeverity("STRONG");
        parameters.setRules(Collections.singletonList(rule));
        DataQualityTask task = new DataQualityTask(context(parameters, "exec-block-1"),
                (value, ctx) -> openH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
        assertEquals(2, reports.size());
        assertEquals("FINAL", reports.get(1).getReportType());
        assertEquals(DataQualityCheckResult.RED.name(), reports.get(1).getRules().get(0).getCheckResult());
    }

    @Test
    void succeedsWhenBlockingDisabledOrPolicyDoesNotMatch() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityParameters disabled = baseParameters();
        disabled.setEnforceBlocking(false);
        disabled.setBlockPolicy(Collections.singletonList("STRONG:RED"));
        DataQualityParameters.Rule strongRule = rule(1L, "COLUMN_NULL_COUNT_FIXED", "nullable_col", null,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0"));
        strongRule.setSeverity("STRONG");
        disabled.setRules(Collections.singletonList(strongRule));
        DataQualityTask disabledTask = new DataQualityTask(context(disabled, "exec-no-block-1"),
                (value, ctx) -> openH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        disabledTask.init();
        disabledTask.handle(null);
        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, disabledTask.getExitStatusCode());

        DataQualityParameters unmatched = baseParameters();
        unmatched.setEnforceBlocking(true);
        unmatched.setBlockPolicy(Collections.singletonList("WEAK:RED"));
        unmatched.setRules(Collections.singletonList(strongRule));
        DataQualityTask unmatchedTask = new DataQualityTask(context(unmatched, "exec-no-block-2"),
                (value, ctx) -> openH2(), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        unmatchedTask.init();
        unmatchedTask.handle(null);
        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, unmatchedTask.getExitStatusCode());
    }

    @Test
    void failsTaskWhenFinalReportCannotBeDelivered() throws Exception {
        DataQualityReportSink sink = request -> {
            if ("FINAL".equals(request.getReportType())) {
                throw new IllegalStateException("master unavailable");
            }
            return DataQualityReportAck.accepted("ACCEPTED");
        };
        DataQualityTask task = new DataQualityTask(context("TABLE_ROW_COUNT_FIXED", "MYSQL"),
                (parameters, ctx) -> openH2(), sink);
        task.init();
        assertThrows(TaskException.class, () -> task.handle(null));
        assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
    }

    private static Connection openH2() throws Exception {
        String database = "quality_test_" + UUID.randomUUID().toString().replace("-", "");
        Connection connection = DriverManager.getConnection(
                "jdbc:h2:mem:" + database + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE dim_order (order_id INT, status VARCHAR(20), "
                    + "amount DECIMAL(10,2), nullable_col INT, stat_date DATE)");
            statement.execute("INSERT INTO dim_order VALUES (1, 'PAID', 10, NULL, DATE '2026-12-21')");
            statement.execute("INSERT INTO dim_order VALUES (2, 'PAID', 20, 2, DATE '2026-12-21')");
            statement.execute("INSERT INTO dim_order VALUES (3, 'DONE', 200, 3, DATE '2026-12-20')");
        }
        return connection;
    }

    private static Connection openCompareH2() throws Exception {
        Connection connection = openH2();
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE dim_order_prev (order_id INT, status VARCHAR(20), "
                    + "amount DECIMAL(10,2))");
            statement.execute("INSERT INTO dim_order_prev VALUES (1, 'PAID', 10)");
            statement.execute("INSERT INTO dim_order_prev VALUES (2, 'PAID', 20)");
        }
        return connection;
    }

    private static Connection openExtraH2() throws Exception {
        Connection connection = openEmptyDatabase();
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE dim_extra (status VARCHAR(20), updated_at TIMESTAMP)");
            statement.execute("INSERT INTO dim_extra VALUES ('OK', CURRENT_TIMESTAMP)");
            statement.execute("INSERT INTO dim_extra VALUES "
                    + "('bad value', DATEADD('MINUTE', -120, CURRENT_TIMESTAMP))");
        }
        return connection;
    }

    private static Connection openEmptyFreshnessH2() throws Exception {
        Connection connection = openEmptyDatabase();
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE dim_empty_fresh (updated_at TIMESTAMP)");
            statement.execute("INSERT INTO dim_empty_fresh VALUES (NULL)");
        }
        return connection;
    }

    private static Connection openEmptyDatabase() throws Exception {
        String database = "quality_test_" + UUID.randomUUID().toString().replace("-", "");
        return DriverManager.getConnection(
                "jdbc:h2:mem:" + database + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
    }

    private static TaskExecutionContext contextWithAllTemplates() {
        DataQualityParameters parameters = baseParameters();
        Map<String, Object> enumParams = new HashMap<>();
        enumParams.put("enumValues", Arrays.asList("PAID"));
        Map<String, Object> rangeParams = new HashMap<>();
        rangeParams.put("min", "0");
        rangeParams.put("max", "50");
        Map<String, Object> customParams = new HashMap<>();
        customParams.put("sql", "SELECT COUNT(*) FROM ${table} WHERE status = 'PAID'");
        parameters.setRules(Arrays.asList(
                rule(1L, "TABLE_ROW_COUNT_FIXED", null, null,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0")),
                rule(2L, "COLUMN_NULL_COUNT_FIXED", "nullable_col", null,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")),
                rule(3L, "COLUMN_DUPLICATE_COUNT_FIXED", "status", null,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")),
                rule(4L, "COLUMN_ENUM_CHECK", "status", enumParams,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")),
                rule(5L, "COLUMN_RANGE_CHECK", "amount", rangeParams,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")),
                rule(6L, "CUSTOM_SQL", null, customParams,
                        threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.EQ, "2"),
                        threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LT, "2"))));
        return context(parameters, "exec-manual-1");
    }

    private static TaskExecutionContext context(String templateCode, String type) {
        DataQualityParameters parameters = baseParameters();
        parameters.setType(type);
        Map<String, Object> params = new HashMap<>();
        if ("CUSTOM_SQL".equals(templateCode)) {
            params.put("sql", "SELECT missing_column FROM ${table}");
        }
        parameters.setRules(Collections.singletonList(rule(1L, templateCode, null, params,
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"))));
        return context(parameters, "exec-manual-1");
    }

    private static DataQualityParameters baseParameters() {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setMonitorId(1L);
        parameters.setMonitorName("monitor");
        parameters.setExecutionNo("exec-manual-1");
        parameters.setDatasource(1);
        parameters.setType("H2");
        parameters.setTable("dim_order");
        parameters.setOwner("tester");
        return parameters;
    }

    private static TaskExecutionContext context(DataQualityParameters parameters, String executionNo) {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        context.setProjectCode(1001L);
        context.setWorkflowInstanceId(7);
        context.setTaskType(TaskConstants.TASK_TYPE_DATA_QUALITY);
        context.setTaskParams(JSONUtils.toJsonString(parameters));
        context.setWorkflowInstanceHost("127.0.0.1:1234");
        context.setPrepareParamsMap(Collections.singletonMap("qualityExecutionNo",
                io.yak.ops.plugin.task.api.model.Property.builder()
                        .prop(executionNo).value(executionNo).build()));
        return context;
    }

    private static DataQualityParameters.Rule rule(long ruleId, String templateCode, String fieldName,
                                                   Map<String, Object> params,
                                                   DataQualityParameters.Threshold... thresholds) {
        DataQualityTemplateCatalog.Template template = DataQualityTemplateCatalog.get(templateCode);
        DataQualityParameters.Rule rule = new DataQualityParameters.Rule();
        rule.setRuleId(ruleId);
        rule.setRuleName("rule-" + ruleId);
        rule.setTemplateCode(templateCode);
        rule.setTemplateName(template == null ? templateCode : template.getName());
        rule.setRuleScope(template == null ? "TABLE" : template.getScope().name());
        rule.setQualityDimension(template == null ? "CUSTOM" : template.getDimension().name());
        rule.setSeverity("WEAK");
        rule.setFieldName(fieldName);
        rule.setThresholds(Arrays.asList(thresholds));
        rule.setParams(params == null ? new HashMap<>() : params);
        rule.setEnabled(true);
        return rule;
    }

    private static DataQualityParameters.Threshold threshold(DataQualityThresholdLevel level,
                                                             DataQualityComparisonOperator operator,
                                                             String value) {
        DataQualityParameters.Threshold threshold = new DataQualityParameters.Threshold();
        threshold.setLevel(level);
        threshold.setOperator(operator);
        threshold.setValue(value);
        return threshold;
    }
}
