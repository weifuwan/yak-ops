package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityThresholdLevel;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Evaluates a metric against rule threshold grades in RED, ORANGE, NORMAL order. */
public class DataQualityMetricEvaluator {

    public Evaluation evaluate(List<DataQualityParameters.Threshold> thresholds, BigDecimal value) {
        BigDecimal metric = required(value, "指标值为空，无法判断质量结果");
        if (thresholds == null || thresholds.isEmpty()) {
            return new Evaluation(DataQualityCheckResult.CHECK_FAILED, null, "规则未配置阈值条件");
        }
        List<DataQualityParameters.Threshold> ordered = new ArrayList<>();
        for (DataQualityParameters.Threshold threshold : thresholds) {
            if (threshold != null) {
                ordered.add(threshold);
            }
        }
        ordered.sort(Comparator.comparingInt(item -> severityOrder(item.getLevel())));
        for (DataQualityParameters.Threshold threshold : ordered) {
            if (threshold.getLevel() == null || threshold.getOperator() == null || threshold.getValue() == null) {
                throw new IllegalArgumentException("规则阈值配置不完整");
            }
            BigDecimal expected = parseDecimal(threshold.getValue(), "规则阈值格式不正确");
            if (matches(threshold.getOperator(), metric, expected)) {
                return new Evaluation(threshold.getLevel().toCheckResult(), threshold, null);
            }
        }
        return new Evaluation(DataQualityCheckResult.CHECK_FAILED, null, "指标值未匹配任何阈值条件");
    }

    public boolean matches(DataQualityComparisonOperator operator, BigDecimal value, BigDecimal threshold) {
        switch (operator) {
            case GT:
                return value.compareTo(threshold) > 0;
            case GTE:
                return value.compareTo(threshold) >= 0;
            case EQ:
                return value.compareTo(threshold) == 0;
            case LTE:
                return value.compareTo(threshold) <= 0;
            case LT:
                return value.compareTo(threshold) < 0;
            default:
                throw new IllegalArgumentException("不支持的质量比较方式：" + operator);
        }
    }

    public static BigDecimal toDecimal(Object value) {
        if (value == null) {
            throw new IllegalArgumentException("质量检查 SQL 返回空指标值");
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return new BigDecimal(value.toString());
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("质量检查 SQL 返回空指标值");
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("质量检查 SQL 返回的指标不是数值：" + text);
        }
    }

    public static String format(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal normalized = value.stripTrailingZeros();
        if (normalized.scale() < 0) {
            normalized = normalized.setScale(0);
        }
        return normalized.toPlainString();
    }

    public static String describeCondition(String templateName, DataQualityParameters.Threshold threshold) {
        String name = templateName == null ? "" : templateName;
        if (threshold == null || threshold.getOperator() == null || threshold.getValue() == null) {
            return name;
        }
        return name + " " + threshold.getOperator().getSymbol() + " " + threshold.getValue();
    }

    public static String summarizeThresholds(String templateName, List<DataQualityParameters.Threshold> thresholds) {
        StringBuilder summary = new StringBuilder(templateName == null ? "" : templateName);
        if (thresholds == null) {
            return summary.toString();
        }
        List<DataQualityParameters.Threshold> ordered = new ArrayList<>(thresholds);
        ordered.sort(Comparator.comparingInt(item -> severityOrder(item.getLevel())));
        for (DataQualityParameters.Threshold threshold : ordered) {
            if (threshold == null || threshold.getOperator() == null || threshold.getValue() == null) {
                continue;
            }
            if (summary.length() > 0) {
                summary.append(' ');
            }
            summary.append(threshold.getOperator().getSymbol()).append(threshold.getValue());
        }
        return summary.toString();
    }

    public static int severityOrder(DataQualityThresholdLevel level) {
        if (level == DataQualityThresholdLevel.RED) {
            return 0;
        }
        if (level == DataQualityThresholdLevel.ORANGE) {
            return 1;
        }
        if (level == DataQualityThresholdLevel.NORMAL) {
            return 2;
        }
        return 3;
    }

    private static BigDecimal required(BigDecimal value, String message) {
        if (value == null) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    public static BigDecimal parseDecimal(String value, String message) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(message);
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(message);
        }
    }

    /** Result of evaluating a metric against the configured threshold grades. */
    public static class Evaluation {

        private final DataQualityCheckResult checkResult;
        private final DataQualityParameters.Threshold matchedThreshold;
        private final String message;

        public Evaluation(DataQualityCheckResult checkResult, DataQualityParameters.Threshold matchedThreshold,
                          String message) {
            this.checkResult = checkResult;
            this.matchedThreshold = matchedThreshold;
            this.message = message;
        }

        public DataQualityCheckResult getCheckResult() {
            return checkResult;
        }

        public DataQualityParameters.Threshold getMatchedThreshold() {
            return matchedThreshold;
        }

        public String getMessage() {
            return message;
        }
    }
}
