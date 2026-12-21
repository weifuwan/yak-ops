package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.plugin.task.api.TaskConstants;
import io.yak.ops.plugin.task.api.TaskException;
import io.yak.ops.plugin.task.api.TaskExecutionContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DataQualityTaskTest {

    @Test
    void executesRulesSendsStartAndFinalReportsAndStopsWhenConfigured() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityReportSink sink = request -> {
            reports.add(request);
            return DataQualityReportAck.accepted("ACCEPTED");
        };
        DataQualityTask task = new DataQualityTask(
                context("STOP", 2), (parameters, ctx) -> openH2(2), sink);
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
        assertEquals(2, reports.size());
        assertEquals("START", reports.get(0).getReportType());
        DataQualityReportRequest finalReport = reports.get(1);
        assertEquals("FINAL", finalReport.getReportType());
        assertEquals("exec-manual-1", finalReport.getExecutionNo());
        assertEquals("1", String.valueOf(finalReport.getMonitorId()));
        assertEquals(2, finalReport.getRules().size());
        assertEquals(DataQualityCheckResult.NOT_PASSED.name(), finalReport.getRules().get(0).getCheckResult());
        assertEquals("2行", finalReport.getRules().get(0).getMetricValue());
        assertEquals(DataQualityCheckResult.NOT_RUN.name(), finalReport.getRules().get(1).getCheckResult());
        assertNotNull(finalReport.getRules().get(1).getErrorMessage());
    }

    @Test
    void continuesAfterFailureWhenConfiguredAndPassesIfAllRulesPass() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityTask task = new DataQualityTask(
                context("CONTINUE", 2), (parameters, ctx) -> openH2(2), request -> {
                    reports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
        DataQualityReportRequest finalReport = reports.get(1);
        assertEquals(DataQualityCheckResult.NOT_PASSED.name(), finalReport.getRules().get(0).getCheckResult());
        assertEquals(DataQualityCheckResult.PASSED.name(), finalReport.getRules().get(1).getCheckResult());

        List<DataQualityReportRequest> passingReports = new ArrayList<>();
        DataQualityTask passing = new DataQualityTask(
                context("CONTINUE", 2, "-1", "0"), (parameters, ctx) -> openH2(2), request -> {
                    passingReports.add(request);
                    return DataQualityReportAck.accepted("ACCEPTED");
                });
        passing.init();
        passing.handle(null);
        assertEquals(TaskConstants.EXIT_CODE_SUCCESS, passing.getExitStatusCode());
        assertEquals(DataQualityCheckResult.PASSED.name(),
                passingReports.get(1).getRules().get(0).getCheckResult());
    }

    @Test
    void marksAllRulesErrorWhenDatasourceConnectionFails() throws Exception {
        List<DataQualityReportRequest> reports = new ArrayList<>();
        DataQualityReportSink sink = request -> {
            reports.add(request);
            return DataQualityReportAck.accepted("ACCEPTED");
        };
        DataQualityTask task = new DataQualityTask(context("CONTINUE", 2), (parameters, ctx) -> {
            throw new IllegalStateException("connection refused");
        }, sink);
        task.init();
        task.handle(null);

        assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
        DataQualityReportRequest finalReport = reports.get(1);
        assertEquals("connection refused", finalReport.getWorkerErrorMessage());
        assertEquals(2, finalReport.getRules().size());
        for (int i = 0; i < finalReport.getRules().size(); i++) {
            assertEquals(DataQualityCheckResult.ERROR.name(), finalReport.getRules().get(i).getCheckResult());
        }
    }

    @Test
    void failsTaskWhenFinalReportCannotBeDelivered() throws Exception {
        DataQualityReportSink sink = request -> {
            if ("FINAL".equals(request.getReportType())) {
                throw new IllegalStateException("master unavailable");
            }
            return DataQualityReportAck.accepted("ACCEPTED");
        };
        DataQualityTask task = new DataQualityTask(
                context("CONTINUE", 2), (parameters, ctx) -> openH2(2), sink);
        task.init();
        assertThrows(TaskException.class, () -> task.handle(null));
        assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
    }

    private static Connection openH2(int rows) throws Exception {
        String database = "quality_test_" + UUID.randomUUID().toString().replace("-", "");
        Connection connection = DriverManager.getConnection(
                "jdbc:h2:mem:" + database + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE dim_order (order_id INT, amount DECIMAL(10,2))");
            for (int i = 1; i <= rows; i++) {
                statement.execute("INSERT INTO dim_order VALUES (" + i + ", " + (i * 10) + ")");
            }
        }
        return connection;
    }

    private static TaskExecutionContext context(String failureAction, int rows) {
        return context(failureAction, rows, "100", "0");
    }

    private static TaskExecutionContext context(String failureAction, int rows,
                                                String firstThreshold, String secondThreshold) {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setMonitorId(1L);
        parameters.setMonitorName("monitor");
        parameters.setDatasource(1);
        parameters.setType("H2");
        parameters.setDatabase(null);
        parameters.setTable("dim_order");
        parameters.setOwner("tester");
        parameters.setRuleFailureAction(failureAction);
        DataQualityParameters.Rule first = rule("first", DataQualityRuleType.TABLE_ROW_COUNT,
                DataQualityComparisonOperator.GT, firstThreshold);
        DataQualityParameters.Rule second = rule("second", DataQualityRuleType.TABLE_ROW_COUNT,
                DataQualityComparisonOperator.GTE, secondThreshold);
        parameters.setRules(Arrays.asList(first, second));

        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskInstanceId(42);
        context.setProjectCode(1001L);
        context.setWorkflowInstanceId(7);
        context.setTaskType(TaskConstants.TASK_TYPE_DATA_QUALITY);
        context.setTaskParams(JSONUtils.toJsonString(parameters));
        context.setWorkflowInstanceHost("127.0.0.1:1234");
        context.setPrepareParamsMap(Collections.singletonMap("qualityExecutionNo", property("exec-manual-1")));
        return context;
    }

    private static DataQualityParameters.Rule rule(String name, DataQualityRuleType type,
                                                   DataQualityComparisonOperator operator, String threshold) {
        DataQualityParameters.Rule rule = new DataQualityParameters.Rule();
        rule.setRuleId(1L);
        rule.setRuleName(name);
        rule.setTemplateCode(type.name());
        rule.setRuleType(type.name());
        rule.setRuleScope(type.getScope().name());
        rule.setQualityDimension(type.getDimension());
        rule.setComparisonOperator(operator.name());
        rule.setThreshold(new BigDecimal(threshold));
        rule.setEnabled(true);
        rule.setSortOrder(0);
        return rule;
    }

    private static io.yak.ops.plugin.task.api.model.Property property(String value) {
        io.yak.ops.plugin.task.api.model.Property property = new io.yak.ops.plugin.task.api.model.Property();
        property.setProp("qualityExecutionNo");
        property.setValue(value);
        property.setType(io.yak.ops.plugin.task.api.enums.DataType.VARCHAR);
        property.setDirect(io.yak.ops.plugin.task.api.enums.Direct.IN);
        return property;
    }
}
