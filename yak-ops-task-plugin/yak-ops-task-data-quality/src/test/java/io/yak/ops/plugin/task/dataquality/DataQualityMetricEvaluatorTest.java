package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityComparisonOperator;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class DataQualityMetricEvaluatorTest {

    private final DataQualityMetricEvaluator evaluator = new DataQualityMetricEvaluator();

    @Test
    void evaluatesAllOperators() {
        BigDecimal ten = new BigDecimal("10");
        assertTrue(evaluator.passes(DataQualityComparisonOperator.GT, ten, null, new BigDecimal("10.1")));
        assertFalse(evaluator.passes(DataQualityComparisonOperator.GT, ten, null, ten));
        assertTrue(evaluator.passes(DataQualityComparisonOperator.GTE, ten, null, ten));
        assertTrue(evaluator.passes(DataQualityComparisonOperator.EQ, ten, null, new BigDecimal("10.000")));
        assertTrue(evaluator.passes(DataQualityComparisonOperator.LTE, ten, null, ten));
        assertTrue(evaluator.passes(DataQualityComparisonOperator.LT, ten, null, new BigDecimal("9.9")));
        assertTrue(evaluator.passes(DataQualityComparisonOperator.BETWEEN, ten,
                new BigDecimal("20"), new BigDecimal("20")));
        assertFalse(evaluator.passes(DataQualityComparisonOperator.BETWEEN, ten,
                new BigDecimal("20"), new BigDecimal("9")));
    }

    @Test
    void formatsExpectedValuesAndParsesMetrics() {
        assertEquals("> 5%", evaluator.expectedValue(
                DataQualityComparisonOperator.GT, new BigDecimal("5.0"), null, "%"));
        assertEquals("1 ~ 10条", evaluator.expectedValue(
                DataQualityComparisonOperator.BETWEEN, new BigDecimal("1"), new BigDecimal("10"), "条"));
        assertEquals("12.5", DataQualityMetricEvaluator.toDecimal(" 12.50 ").toPlainString());
        assertThrows(IllegalArgumentException.class, () -> DataQualityMetricEvaluator.toDecimal(null));
        assertThrows(IllegalArgumentException.class, () -> DataQualityMetricEvaluator.toDecimal("abc"));
    }
}
