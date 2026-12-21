package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityReportType;
import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.common.utils.DateUtils;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.extract.master.transportor.DataQualityRuleResultReport;
import io.yak.ops.plugin.task.api.AbstractTask;
import io.yak.ops.plugin.task.api.TaskCallBack;
import io.yak.ops.plugin.task.api.TaskConstants;
import io.yak.ops.plugin.task.api.TaskException;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.api.enums.DataType;
import io.yak.ops.plugin.task.api.model.Property;
import io.yak.ops.plugin.task.api.parameters.AbstractParameters;
import io.yak.ops.plugin.task.api.utils.ParameterUtils;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

/** Executes a frozen quality monitor snapshot sequentially on the Worker. */
@Slf4j
public class DataQualityTask extends AbstractTask {

    public static final String QUALITY_EXECUTION_NO_PARAM = "qualityExecutionNo";

    private final DataQualitySqlCompiler compiler;
    private final DataQualityMetricEvaluator evaluator;
    private final DataQualityConnectionProvider connectionProvider;
    private final DataQualityReportSink reportSink;

    private DataQualityParameters parameters;
    private volatile PreparedStatement activeStatement;
    private volatile Connection activeConnection;
    private volatile boolean canceled;

    public DataQualityTask(TaskExecutionContext taskRequest) {
        this(taskRequest, new DatasourceQualityConnectionProvider(), new DataQualityReportPublisher(taskRequest));
    }

    DataQualityTask(TaskExecutionContext taskRequest, DataQualityConnectionProvider connectionProvider,
                    DataQualityReportSink reportSink) {
        super(taskRequest);
        this.connectionProvider = connectionProvider;
        this.reportSink = reportSink;
        this.compiler = new DataQualitySqlCompiler();
        this.evaluator = new DataQualityMetricEvaluator();
    }

    @Override
    public void init() {
        try {
            parameters = JSONUtils.parseObject(taskRequest.getTaskParams(), DataQualityParameters.class);
            if (parameters == null || !parameters.checkParameters()) {
                throw new TaskException("Invalid DATA_QUALITY task configuration");
            }
        } catch (TaskException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            String reason = exception.getMessage();
            String message = reason == null || reason.trim().isEmpty()
                    ? "Invalid DATA_QUALITY task configuration"
                    : "Invalid DATA_QUALITY task configuration: " + reason;
            throw new TaskException(message, exception);
        }
    }

    @Override
    public void handle(TaskCallBack taskCallBack) throws TaskException {
        long startedAt = System.currentTimeMillis();
        String executionNo = resolveExecutionNo();
        List<DataQualityParameters.Rule> rules = enabledRules();
        List<DataQualityRuleResultReport> results = new ArrayList<>();
        boolean workerFailure = false;
        String workerErrorMessage = null;

        publishStart(executionNo, startedAt);

        Connection connection = null;
        try {
            connection = connectionProvider.open(parameters, taskRequest);
            activeConnection = connection;
        } catch (Exception exception) {
            workerFailure = true;
            workerErrorMessage = message(exception);
            log.error("DATA_QUALITY could not open datasource, monitorId={}, reason={}",
                    parameters.getMonitorId(), workerErrorMessage);
            for (DataQualityParameters.Rule rule : rules) {
                results.add(errorResult(rule, null, null, workerErrorMessage, 0L));
            }
        }

        if (connection != null) {
            try {
                int timeoutSeconds = parameters.queryTimeoutSecondsOrDefault();
                for (int index = 0; index < rules.size(); index++) {
                    if (canceled) {
                        markRemainingRules(rules, index, results, "任务已取消");
                        break;
                    }
                    DataQualityParameters.Rule rule = rules.get(index);
                    DataQualityRuleResultReport result = executeRule(connection, rule, executionNo, timeoutSeconds);
                    results.add(result);
                    logRuleResult(result);
                    if (canceled) {
                        markRemainingRules(rules, index + 1, results, "任务已取消");
                        break;
                    }
                    if (!DataQualityCheckResult.PASSED.name().equals(result.getCheckResult())
                            && parameters.failureAction() == DataQualityRuleFailureAction.STOP) {
                        markRemainingRules(rules, index + 1, results, "前序规则失败，已按监控策略停止执行");
                        break;
                    }
                }
            } finally {
                closeConnectionQuietly();
            }
        }

        long finishedAt = System.currentTimeMillis();
        boolean allPassed = !workerFailure && !canceled && allRulesPassed(results, rules);
        if (canceled) {
            setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
        } else if (allPassed) {
            setExitStatusCode(TaskConstants.EXIT_CODE_SUCCESS);
        } else {
            setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
        }

        try {
            publishFinal(executionNo, startedAt, finishedAt, results, workerFailure,
                    workerErrorMessage, canceled);
        } catch (Exception exception) {
            setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
            throw new TaskException("Failed to deliver DATA_QUALITY final report", exception);
        }

        if (allPassed) {
            log.info("DATA_QUALITY passed, taskInstanceId={}, monitorId={}, rules={}",
                    taskRequest.getTaskInstanceId(), parameters.getMonitorId(), results.size());
        } else if (!canceled) {
            log.error("DATA_QUALITY did not pass, taskInstanceId={}, monitorId={}, workerFailure={}",
                    taskRequest.getTaskInstanceId(), parameters.getMonitorId(), workerFailure);
        }
    }

    @Override
    public void cancel() throws TaskException {
        canceled = true;
        PreparedStatement statement = activeStatement;
        if (statement != null) {
            try {
                statement.cancel();
            } catch (SQLException exception) {
                log.debug("Could not cancel active quality statement", exception);
            }
        }
        closeConnectionQuietly();
        setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
    }

    @Override
    public AbstractParameters getParameters() {
        return parameters;
    }

    private DataQualityRuleResultReport executeRule(
                                                    Connection connection, DataQualityParameters.Rule rule,
                                                    String executionNo, int timeoutSeconds) {
        long ruleStartedAt = System.currentTimeMillis();
        String sql = null;
        String expected = null;
        try {
            DataQualitySqlCompiler.CompiledRule compiled = compiler.compile(parameters, rule);
            expected = compiled.getExpectedValue();
            PreparedSql prepared = prepareSql(compiled.getSql());
            sql = prepared.sql;
            try (PreparedStatement statement = connection.prepareStatement(prepared.sql)) {
                activeStatement = statement;
                statement.setQueryTimeout(timeoutSeconds);
                statement.setMaxRows(1);
                bindParameters(statement, prepared.params);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new IllegalArgumentException("质量检查 SQL 没有返回指标数据");
                    }
                    BigDecimal metric = DataQualityMetricEvaluator.toDecimal(resultSet.getObject(1));
                    boolean passed = evaluator.passes(
                            compiled.getOperator(), compiled.getThreshold(), compiled.getThresholdEnd(), metric);
                    String metricValue = DataQualityMetricEvaluator.format(metric)
                            + (compiled.getUnit() == null ? "" : compiled.getUnit());
                    return ruleResult(rule, passed ? DataQualityCheckResult.PASSED
                            : DataQualityCheckResult.NOT_PASSED,
                            metricValue, expected, sql, null,
                            elapsed(ruleStartedAt));
                }
            } finally {
                activeStatement = null;
            }
        } catch (Exception exception) {
            if (canceled) {
                return ruleResult(rule, DataQualityCheckResult.NOT_RUN, null, expected, sql,
                        "任务已取消", elapsed(ruleStartedAt));
            }
            String errorMessage = message(exception);
            log.warn("DATA_QUALITY rule failed, executionNo={}, rule={}, reason={}",
                    executionNo, rule.getRuleName(), errorMessage);
            return ruleResult(rule, DataQualityCheckResult.ERROR, null, expected, sql,
                    errorMessage, elapsed(ruleStartedAt));
        }
    }

    private PreparedSql prepareSql(String sql) {
        long scheduleTime = taskRequest.getScheduleTime();
        String prepared = ParameterUtils.replaceScheduleTime(
                sql,
                DateUtils.timeStampToDate(scheduleTime > 0L ? scheduleTime : System.currentTimeMillis()));
        Map<String, Property> paramsMap = taskRequest.getPrepareParamsMap();
        Map<Integer, Property> sqlParams = new HashMap<>();
        if (paramsMap != null && !paramsMap.isEmpty()) {
            setSqlParamsMap(prepared, sqlParams, paramsMap, taskRequest.getTaskInstanceId());
            prepared = ParameterUtils.expandListParameter(sqlParams, prepared);
        }
        return new PreparedSql(prepared, sqlParams);
    }

    private void bindParameters(PreparedStatement statement, Map<Integer, Property> params) throws Exception {
        for (Map.Entry<Integer, Property> entry : params.entrySet()) {
            Property property = entry.getValue();
            DataType type = property.getType() == null ? DataType.VARCHAR : property.getType();
            ParameterUtils.setInParameter(entry.getKey(), statement, type, property.getValue());
        }
    }

    private void publishStart(String executionNo, long startedAt) {
        DataQualityReportRequest request = baseReport(executionNo, DataQualityReportType.START, startedAt, null)
                .rules(new ArrayList<DataQualityRuleResultReport>())
                .build();
        try {
            DataQualityReportAck ack = reportSink.publish(request);
            log.debug("DATA_QUALITY start report accepted, executionNo={}, result={}",
                    executionNo, ack.getResult());
        } catch (Exception exception) {
            log.warn("DATA_QUALITY start report could not be delivered, executionNo={}", executionNo, exception);
        }
    }

    private void publishFinal(String executionNo, long startedAt, long finishedAt,
                              List<DataQualityRuleResultReport> results, boolean workerFailure,
                              String workerErrorMessage, boolean wasCanceled) throws Exception {
        DataQualityReportRequest request = baseReport(executionNo, DataQualityReportType.FINAL, startedAt, finishedAt)
                .durationMs(Math.max(0L, finishedAt - startedAt))
                .workerErrorMessage(workerErrorMessage)
                .canceled(wasCanceled)
                .rules(results)
                .build();
        DataQualityReportAck ack = reportSink.publish(request);
        log.debug("DATA_QUALITY final report accepted, executionNo={}, result={}",
                executionNo, ack.getResult());
    }

    private DataQualityReportRequest.DataQualityReportRequestBuilder baseReport(
                                                                                String executionNo,
                                                                                DataQualityReportType type,
                                                                                long startedAt, Long finishedAt) {
        return DataQualityReportRequest.builder()
                .protocolVersion(1)
                .reportType(type.name())
                .executionNo(executionNo)
                .taskInstanceId(taskRequest.getTaskInstanceId())
                .projectCode(taskRequest.getProjectCode())
                .monitorId(parameters.getMonitorId())
                .monitorName(parameters.getMonitorName())
                .dimensionTableId(parameters.getDimensionTableId())
                .publishId(parameters.getPublishId())
                .datasourceId(parameters.getDatasource())
                .datasourceName(parameters.getDatasourceName())
                .databaseName(parameters.getDatabase())
                .tableName(parameters.getTable())
                .workflowInstanceId(taskRequest.getWorkflowInstanceId())
                .scheduleTime(taskRequest.getScheduleTime() > 0L ? taskRequest.getScheduleTime() : null)
                .startedAt(startedAt)
                .finishedAt(finishedAt)
                .operatorName(parameters.getOwner());
    }

    private String resolveExecutionNo() {
        Map<String, Property> params = taskRequest.getPrepareParamsMap();
        if (params == null) {
            return null;
        }
        Property property = params.get(QUALITY_EXECUTION_NO_PARAM);
        if (property == null || property.getValue() == null || property.getValue().trim().isEmpty()) {
            return null;
        }
        return property.getValue().trim();
    }

    private List<DataQualityParameters.Rule> enabledRules() {
        List<DataQualityParameters.Rule> rules = new ArrayList<>();
        if (parameters.getRules() != null) {
            for (DataQualityParameters.Rule rule : parameters.getRules()) {
                if (parameters.isEnabled(rule)) {
                    rules.add(rule);
                }
            }
        }
        return rules;
    }

    private void markRemainingRules(List<DataQualityParameters.Rule> rules, int startIndex,
                                    List<DataQualityRuleResultReport> results, String reason) {
        for (int index = startIndex; index < rules.size(); index++) {
            results.add(ruleResult(rules.get(index), DataQualityCheckResult.NOT_RUN, null, null, null,
                    reason, 0L));
        }
    }

    private DataQualityRuleResultReport errorResult(DataQualityParameters.Rule rule, String expected,
                                                    String sql, String message, long durationMs) {
        return ruleResult(rule, DataQualityCheckResult.ERROR, null, expected, sql, message, durationMs);
    }

    private DataQualityRuleResultReport ruleResult(DataQualityParameters.Rule rule,
                                                   DataQualityCheckResult result, String metricValue,
                                                   String expectedValue, String sql, String errorMessage,
                                                   long durationMs) {
        return DataQualityRuleResultReport.builder()
                .ruleId(rule.getRuleId())
                .ruleName(rule.getRuleName())
                .templateCode(rule.getTemplateCode())
                .ruleType(rule.getRuleType())
                .columnName(rule.getColumnName())
                .checkResult(result.name())
                .metricValue(metricValue)
                .expectedValue(expectedValue)
                .executedSql(sql)
                .errorMessage(errorMessage)
                .durationMs(durationMs)
                .build();
    }

    private boolean allRulesPassed(List<DataQualityRuleResultReport> results,
                                   List<DataQualityParameters.Rule> rules) {
        if (rules.isEmpty() || results.size() < rules.size()) {
            return false;
        }
        for (DataQualityRuleResultReport result : results) {
            if (!DataQualityCheckResult.PASSED.name().equals(result.getCheckResult())) {
                return false;
            }
        }
        return true;
    }

    private void logRuleResult(DataQualityRuleResultReport result) {
        log.info("DATA_QUALITY rule result, rule={}, type={}, result={}, metric={}, expected={}, durationMs={}",
                result.getRuleName(), result.getRuleType(), result.getCheckResult(),
                result.getMetricValue(), result.getExpectedValue(), result.getDurationMs());
        if (result.getErrorMessage() != null) {
            log.warn("DATA_QUALITY rule error, rule={}, message={}", result.getRuleName(), result.getErrorMessage());
        }
    }

    private void closeConnectionQuietly() {
        Connection connection = activeConnection;
        activeConnection = null;
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException exception) {
                log.debug("Could not close DATA_QUALITY datasource connection", exception);
            }
        }
    }

    private static long elapsed(long startedAt) {
        return Math.max(0L, System.currentTimeMillis() - startedAt);
    }

    private static String message(Throwable throwable) {
        String message = throwable == null ? null : throwable.getMessage();
        String normalized = message == null || message.trim().isEmpty()
                ? (throwable == null ? "unknown error" : throwable.getClass().getSimpleName())
                : message.trim();
        return normalized.length() <= 1000 ? normalized : normalized.substring(0, 1000);
    }

    private static final class PreparedSql {

        private final String sql;
        private final Map<Integer, Property> params;

        private PreparedSql(String sql, Map<Integer, Property> params) {
            this.sql = sql;
            this.params = params;
        }
    }
}
