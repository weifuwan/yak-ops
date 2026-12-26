package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityReportType;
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
            if (parameters == null || !parameters.checkParameters() || parameters.isReferenceOnly()) {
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
        String workerErrorMessage = null;

        publishStart(executionNo, startedAt);

        Connection connection = null;
        try {
            connection = connectionProvider.open(parameters, taskRequest);
            activeConnection = connection;
        } catch (Exception exception) {
            workerErrorMessage = message(exception);
            log.error("DATA_QUALITY could not open datasource, executionNo={}, monitorId={}, reason={}",
                    executionNo, parameters.getMonitorId(), workerErrorMessage);
            long now = System.currentTimeMillis();
            for (DataQualityParameters.Rule rule : rules) {
                results.add(ruleResult(rule, DataQualityCheckResult.CHECK_FAILED, null, null, null,
                        workerErrorMessage, now, now, 0L));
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
                }
            } finally {
                closeConnectionQuietly();
            }
        }

        long finishedAt = System.currentTimeMillis();
        boolean blockTriggered = !canceled && isBlockingTriggered(rules, results);
        if (canceled) {
            setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
        } else if (blockTriggered) {
            setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
        } else {
            setExitStatusCode(TaskConstants.EXIT_CODE_SUCCESS);
        }

        try {
            publishFinal(executionNo, startedAt, finishedAt, results, workerErrorMessage, canceled);
        } catch (Exception exception) {
            setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
            throw new TaskException("Failed to deliver DATA_QUALITY final report", exception);
        }

        if (blockTriggered) {
            log.warn("DATA_QUALITY blocked downstream workflow, taskInstanceId={}, executionNo={}, monitorId={}",
                    taskRequest.getTaskInstanceId(), executionNo, parameters.getMonitorId());
        }
        log.info("DATA_QUALITY finished, taskInstanceId={}, executionNo={}, monitorId={}, rules={}, "
                + "canceled={}, blockTriggered={}", taskRequest.getTaskInstanceId(), executionNo,
                parameters.getMonitorId(), results.size(), canceled, blockTriggered);
    }

    private boolean isBlockingTriggered(List<DataQualityParameters.Rule> rules,
                                        List<DataQualityRuleResultReport> results) {
        if (!Boolean.TRUE.equals(parameters.getEnforceBlocking())
                || parameters.getBlockPolicy() == null || parameters.getBlockPolicy().isEmpty()) {
            return false;
        }
        Map<Long, DataQualityParameters.Rule> rulesById = new HashMap<>();
        for (DataQualityParameters.Rule rule : rules) {
            if (rule != null && rule.getRuleId() != null) {
                rulesById.put(rule.getRuleId(), rule);
            }
        }
        for (DataQualityRuleResultReport result : results) {
            DataQualityParameters.Rule rule = result.getRuleId() == null
                    ? null
                    : rulesById.get(result.getRuleId());
            if (rule == null || rule.getSeverity() == null || result.getCheckResult() == null) {
                continue;
            }
            String combo = rule.getSeverity().trim().toUpperCase(java.util.Locale.ROOT)
                    + ":" + result.getCheckResult().trim().toUpperCase(java.util.Locale.ROOT);
            for (String configured : parameters.getBlockPolicy()) {
                if (configured != null
                        && combo.equals(configured.trim().toUpperCase(java.util.Locale.ROOT))) {
                    return true;
                }
            }
        }
        return false;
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

    private DataQualityRuleResultReport executeRule(Connection connection, DataQualityParameters.Rule rule,
                                                    String executionNo, int timeoutSeconds) {
        long ruleStartedAt = System.currentTimeMillis();
        String sql = null;
        String compareSql = null;
        try {
            DataQualitySqlCompiler.CompiledRule compiled = compiler.compile(parameters, rule);
            PreparedSql prepared = prepareSql(compiled.getSql());
            sql = prepared.sql;
            BigDecimal rawMetric = executeMetricQuery(connection, prepared, timeoutSeconds);
            String rawMetricValue = DataQualityMetricEvaluator.format(rawMetric);
            String compareMetricValue = null;
            BigDecimal metric = rawMetric;
            String unit = compiled.getUnit();
            String baselineNote = null;
            String compareMode = rule.getCompareMode() == null ? "FIXED" : rule.getCompareMode().trim();
            if (compiled.getCompareSql() != null) {
                PreparedSql comparePrepared = prepareSql(compiled.getCompareSql());
                compareSql = comparePrepared.sql;
                BigDecimal compareMetric = executeMetricQuery(connection, comparePrepared, timeoutSeconds);
                compareMetricValue = DataQualityMetricEvaluator.format(compareMetric);
                if ("TABLE_ROW_COUNT_COMPARE_RATIO".equals(rule.getTemplateCode())) {
                    if (compareMetric.signum() == 0) {
                        long ruleFinishedAt = System.currentTimeMillis();
                        return ruleResult(rule, DataQualityCheckResult.CHECK_FAILED,
                                metricValue(rawMetric, unit), rawMetricValue, null, null, null,
                                compareMetricValue, compareSql, null, sql,
                                "对比数据集行数为 0，无法计算对比比率", ruleStartedAt, ruleFinishedAt,
                                Math.max(0L, ruleFinishedAt - ruleStartedAt));
                    }
                    metric = rawMetric.subtract(compareMetric)
                            .divide(compareMetric, 6, java.math.RoundingMode.HALF_UP);
                } else {
                    metric = rawMetric.subtract(compareMetric);
                }
            } else if ("PERIOD_DIFF".equalsIgnoreCase(compareMode)
                    || "PERIOD_RATIO".equalsIgnoreCase(compareMode)) {
                if (Boolean.TRUE.equals(rule.getBaselineMissing()) || isBlank(rule.getBaselineValue())) {
                    long ruleFinishedAt = System.currentTimeMillis();
                    String reason = isBlank(rule.getBaselineDate()) ? "缺少基准数据"
                            : "缺少基准数据（基准日期：" + rule.getBaselineDate() + "）";
                    return ruleResult(rule, DataQualityCheckResult.CHECK_FAILED,
                            metricValue(rawMetric, unit), rawMetricValue, rule.getBaselineValue(),
                            rule.getBaselineDate(), true, null, compareSql, null, sql, reason,
                            ruleStartedAt, ruleFinishedAt, Math.max(0L, ruleFinishedAt - ruleStartedAt));
                }
                BigDecimal baseline = parseMetricValue(rule.getBaselineValue());
                if (baseline == null) {
                    long ruleFinishedAt = System.currentTimeMillis();
                    return ruleResult(rule, DataQualityCheckResult.CHECK_FAILED,
                            metricValue(rawMetric, unit), rawMetricValue, rule.getBaselineValue(),
                            rule.getBaselineDate(), false, null, compareSql, null, sql,
                            "基准值格式不正确", ruleStartedAt, ruleFinishedAt,
                            Math.max(0L, ruleFinishedAt - ruleStartedAt));
                }
                if ("PERIOD_RATIO".equalsIgnoreCase(compareMode)) {
                    if (baseline.signum() == 0) {
                        long ruleFinishedAt = System.currentTimeMillis();
                        return ruleResult(rule, DataQualityCheckResult.CHECK_FAILED,
                                metricValue(rawMetric, unit), rawMetricValue,
                                DataQualityMetricEvaluator.format(baseline), rule.getBaselineDate(),
                                false, null, compareSql, null, sql, "基准值为 0，无法计算周期比率",
                                ruleStartedAt, ruleFinishedAt,
                                Math.max(0L, ruleFinishedAt - ruleStartedAt));
                    }
                    metric = rawMetric.subtract(baseline)
                            .divide(baseline, 6, java.math.RoundingMode.HALF_UP);
                    unit = null;
                } else {
                    metric = rawMetric.subtract(baseline);
                }
                baselineNote = "（基准日期：" + rule.getBaselineDate() + "，基准值："
                        + DataQualityMetricEvaluator.format(baseline) + "）";
            }
            DataQualityMetricEvaluator.Evaluation evaluation = evaluator.evaluate(rule.getThresholds(), metric);
            DataQualityCheckResult checkResult = evaluation.getCheckResult();
            String resultMessage = evaluation.getMatchedThreshold() == null ? null
                    : DataQualityMetricEvaluator.describeCondition(
                            rule.getTemplateName(), evaluation.getMatchedThreshold());
            if (resultMessage != null && baselineNote != null) {
                resultMessage = resultMessage + baselineNote;
            }
            String errorMessage = checkResult == DataQualityCheckResult.CHECK_FAILED
                    ? evaluation.getMessage()
                    : null;
            long ruleFinishedAt = System.currentTimeMillis();
            return ruleResult(rule, checkResult, metricValue(metric, unit), rawMetricValue,
                    rule.getBaselineValue(), rule.getBaselineDate(), rule.getBaselineMissing(),
                    compareMetricValue, compareSql, resultMessage, sql, errorMessage,
                    ruleStartedAt, ruleFinishedAt, Math.max(0L, ruleFinishedAt - ruleStartedAt));
        } catch (Exception exception) {
            long ruleFinishedAt = System.currentTimeMillis();
            if (canceled) {
                return ruleResult(rule, DataQualityCheckResult.NOT_RUN, null, null, null, null, null,
                        null, compareSql, null, sql, "任务已取消", ruleStartedAt, ruleFinishedAt,
                        Math.max(0L, ruleFinishedAt - ruleStartedAt));
            }
            String errorMessage = message(exception);
            log.warn("DATA_QUALITY rule failed, executionNo={}, rule={}, reason={}",
                    executionNo, rule.getRuleName(), errorMessage);
            return ruleResult(rule, DataQualityCheckResult.CHECK_FAILED, null, null,
                    rule.getBaselineValue(), rule.getBaselineDate(), rule.getBaselineMissing(),
                    null, compareSql, null, sql, errorMessage, ruleStartedAt, ruleFinishedAt,
                    Math.max(0L, ruleFinishedAt - ruleStartedAt));
        }
    }

    private BigDecimal executeMetricQuery(Connection connection, PreparedSql prepared, int timeoutSeconds)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(prepared.sql)) {
            activeStatement = statement;
            statement.setQueryTimeout(timeoutSeconds);
            statement.setMaxRows(1);
            bindParameters(statement, prepared.params);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalArgumentException("质量检查 SQL 没有返回指标数据");
                }
                return DataQualityMetricEvaluator.toDecimal(resultSet.getObject(1));
            }
        } finally {
            activeStatement = null;
        }
    }

    private static String metricValue(BigDecimal metric, String unit) {
        return DataQualityMetricEvaluator.format(metric) + (unit == null ? "" : unit);
    }

    private static BigDecimal parseMetricValue(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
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
                .rules(new ArrayList<>())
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
                              List<DataQualityRuleResultReport> results, String workerErrorMessage,
                              boolean wasCanceled) throws Exception {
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

    private DataQualityReportRequest.DataQualityReportRequestBuilder baseReport(String executionNo,
                                                                                DataQualityReportType type,
                                                                                long startedAt, Long finishedAt) {
        return DataQualityReportRequest.builder()
                .protocolVersion(1)
                .reportType(type.name())
                .executionNo(executionNo)
                .taskInstanceId(taskRequest.getTaskInstanceId())
                .projectCode(taskRequest.getProjectCode())
                .monitorId(parameters.getMonitorId())
                .workflowInstanceId(taskRequest.getWorkflowInstanceId())
                .scheduleTime(taskRequest.getScheduleTime() > 0L ? taskRequest.getScheduleTime() : null)
                .startedAt(startedAt)
                .finishedAt(finishedAt);
    }

    private String resolveExecutionNo() {
        if (parameters.getExecutionNo() != null && !parameters.getExecutionNo().trim().isEmpty()) {
            return parameters.getExecutionNo().trim();
        }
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
        long now = System.currentTimeMillis();
        for (int index = startIndex; index < rules.size(); index++) {
            results.add(ruleResult(rules.get(index), DataQualityCheckResult.NOT_RUN, null, null, null,
                    reason, now, now, 0L));
        }
    }

    private DataQualityRuleResultReport ruleResult(DataQualityParameters.Rule rule,
                                                   DataQualityCheckResult result, String metricValue,
                                                   String resultMessage, String sql, String errorMessage,
                                                   long startedAt, long finishedAt, long durationMs) {
        return ruleResult(rule, result, metricValue, null, null, null, null, null, null,
                resultMessage, sql, errorMessage, startedAt, finishedAt, durationMs);
    }

    private DataQualityRuleResultReport ruleResult(DataQualityParameters.Rule rule,
                                                   DataQualityCheckResult result, String metricValue,
                                                   String rawMetricValue, String baselineValue,
                                                   String baselineDate, Boolean baselineMissing,
                                                   String compareMetricValue, String compareSql,
                                                   String resultMessage, String executedSql, String errorMessage,
                                                   long startedAt, long finishedAt, long durationMs) {
        return DataQualityRuleResultReport.builder()
                .ruleId(rule.getRuleId())
                .checkResult(result.name())
                .metricValue(metricValue)
                .rawMetricValue(rawMetricValue)
                .baselineValue(baselineValue)
                .baselineDate(baselineDate)
                .baselineMissing(baselineMissing)
                .compareMetricValue(compareMetricValue)
                .compareSql(compareSql)
                .resultMessage(resultMessage)
                .executedSql(executedSql)
                .errorMessage(errorMessage)
                .durationMs(durationMs)
                .startedAt(startedAt)
                .finishedAt(finishedAt)
                .build();
    }

    private void logRuleResult(DataQualityRuleResultReport result) {
        log.info("DATA_QUALITY rule result, ruleId={}, result={}, metric={}, durationMs={}",
                result.getRuleId(), result.getCheckResult(), result.getMetricValue(), result.getDurationMs());
        if (result.getErrorMessage() != null) {
            log.warn("DATA_QUALITY rule error, ruleId={}, message={}",
                    result.getRuleId(), result.getErrorMessage());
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
