package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityComparisonOperator;

import java.math.BigDecimal;

/** Evaluates quality metric values against frozen thresholds. */
public class DataQualityMetricEvaluator {

    public boolean passes(DataQualityComparisonOperator operator, BigDecimal threshold,
                          BigDecimal thresholdEnd, BigDecimal value) {
        BigDecimal first = required(value, "指标值为空，无法判断质量结果");
        BigDecimal expected = required(threshold, "规则阈值不能为空");
        if (operator == null) {
            operator = DataQualityComparisonOperator.EQ;
        }
        switch (operator) {
            case GT:
                return first.compareTo(expected) > 0;
            case GTE:
                return first.compareTo(expected) >= 0;
            case EQ:
                return first.compareTo(expected) == 0;
            case LTE:
                return first.compareTo(expected) <= 0;
            case LT:
                return first.compareTo(expected) < 0;
            case BETWEEN:
                BigDecimal end = required(thresholdEnd, "区间规则缺少最大阈值");
                return first.compareTo(expected) >= 0 && first.compareTo(end) <= 0;
            default:
                throw new IllegalArgumentException("不支持的质量比较方式：" + operator);
        }
    }

    public String expectedValue(DataQualityComparisonOperator operator, BigDecimal threshold,
                                BigDecimal thresholdEnd, String unit) {
        if (operator == null) {
            operator = DataQualityComparisonOperator.EQ;
        }
        String suffix = unit == null ? "" : unit;
        if (operator == DataQualityComparisonOperator.BETWEEN) {
            return format(threshold) + " ~ " + format(thresholdEnd) + suffix;
        }
        return operator.getSymbol() + " " + format(threshold) + suffix;
    }

    public static String format(BigDecimal value) {
        if (value == null) {
            return "--";
        }
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() < 0
                ? normalized.setScale(0).toPlainString()
                : normalized.toPlainString();
    }

    public static BigDecimal toDecimal(Object value) {
        if (value == null) {
            throw new IllegalArgumentException("质量指标为空，可能是检查对象没有有效数据");
        }
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).stripTrailingZeros();
        }
        if (value instanceof Number) {
            return new BigDecimal(value.toString()).stripTrailingZeros();
        }
        try {
            return new BigDecimal(String.valueOf(value).trim()).stripTrailingZeros();
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("质量检查结果不是可比较的数值：" + value, exception);
        }
    }

    private static BigDecimal required(BigDecimal value, String message) {
        if (value == null) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }
}
