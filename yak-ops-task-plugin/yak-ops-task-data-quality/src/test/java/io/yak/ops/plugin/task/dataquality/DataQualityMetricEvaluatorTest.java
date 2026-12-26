package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityThresholdLevel;

import java.math.BigDecimal;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

class DataQualityMetricEvaluatorTest {

    private final DataQualityMetricEvaluator evaluator = new DataQualityMetricEvaluator();

    @Test
    void evaluatesOperators() {
        BigDecimal ten = new BigDecimal("10");
        assertTrue(evaluator.matches(DataQualityComparisonOperator.GT, new BigDecimal("10.1"), ten));
        assertFalse(evaluator.matches(DataQualityComparisonOperator.GT, ten, ten));
        assertTrue(evaluator.matches(DataQualityComparisonOperator.GTE, ten, ten));
        assertTrue(evaluator.matches(DataQualityComparisonOperator.EQ, new BigDecimal("10.000"), ten));
        assertTrue(evaluator.matches(DataQualityComparisonOperator.LTE, ten, ten));
        assertTrue(evaluator.matches(DataQualityComparisonOperator.LT, new BigDecimal("9.9"), ten));
    }

    @Test
    void prefersMostSevereMatchingThreshold() {
        DataQualityParameters.Threshold normal = threshold(DataQualityThresholdLevel.NORMAL,
                DataQualityComparisonOperator.GT, "0");
        DataQualityParameters.Threshold orange = threshold(DataQualityThresholdLevel.ORANGE,
                DataQualityComparisonOperator.GT, "5");
        DataQualityParameters.Threshold red = threshold(DataQualityThresholdLevel.RED,
                DataQualityComparisonOperator.GT, "10");
        DataQualityMetricEvaluator.Evaluation high = evaluator.evaluate(
                Arrays.asList(normal, orange, red), new BigDecimal("12"));
        assertEquals(DataQualityCheckResult.RED, high.getCheckResult());
        assertEquals(red, high.getMatchedThreshold());

        DataQualityMetricEvaluator.Evaluation middle = evaluator.evaluate(
                Arrays.asList(normal, orange, red), new BigDecimal("6"));
        assertEquals(DataQualityCheckResult.ORANGE, middle.getCheckResult());
        assertEquals(orange, middle.getMatchedThreshold());

        DataQualityMetricEvaluator.Evaluation low = evaluator.evaluate(
                Arrays.asList(normal, orange, red), new BigDecimal("2"));
        assertEquals(DataQualityCheckResult.PASSED, low.getCheckResult());
        assertEquals(normal, low.getMatchedThreshold());
    }

    @Test
    void returnsCheckFailedWhenNoThresholdMatches() {
        DataQualityParameters.Threshold normal = threshold(DataQualityThresholdLevel.NORMAL,
                DataQualityComparisonOperator.LTE, "5");
        DataQualityParameters.Threshold red = threshold(DataQualityThresholdLevel.RED,
                DataQualityComparisonOperator.GT, "10");
        DataQualityMetricEvaluator.Evaluation result = evaluator.evaluate(
                Arrays.asList(normal, red), new BigDecimal("7"));
        assertEquals(DataQualityCheckResult.CHECK_FAILED, result.getCheckResult());
        assertEquals("指标值未匹配任何阈值条件", result.getMessage());
    }

    @Test
    void formatsAndParsesMetrics() {
        assertEquals("12.5", DataQualityMetricEvaluator.format(new BigDecimal("12.50")));
        assertEquals("0", DataQualityMetricEvaluator.format(new BigDecimal("0.0")));
        assertEquals(new BigDecimal("12.50"), DataQualityMetricEvaluator.toDecimal(" 12.50 "));
        assertThrows(IllegalArgumentException.class, () -> DataQualityMetricEvaluator.toDecimal(null));
        assertThrows(IllegalArgumentException.class, () -> DataQualityMetricEvaluator.toDecimal("abc"));
        assertThrows(IllegalArgumentException.class,
                () -> DataQualityMetricEvaluator.parseDecimal("bad", "invalid threshold"));
    }

    @Test
    void summarizesThresholdsInSeverityOrder() {
        DataQualityParameters.Threshold normal = threshold(DataQualityThresholdLevel.NORMAL,
                DataQualityComparisonOperator.GT, "0");
        DataQualityParameters.Threshold red = threshold(DataQualityThresholdLevel.RED,
                DataQualityComparisonOperator.LTE, "0");
        assertEquals("表行数-固定值 <=0 >0",
                DataQualityMetricEvaluator.summarizeThresholds("表行数-固定值", Arrays.asList(normal, red)));
    }

    private static DataQualityParameters.Threshold threshold(DataQualityThresholdLevel level,
                                                             DataQualityComparisonOperator operator, String value) {
        DataQualityParameters.Threshold threshold = new DataQualityParameters.Threshold();
        threshold.setLevel(level);
        threshold.setOperator(operator);
        threshold.setValue(value);
        return threshold;
    }
}
