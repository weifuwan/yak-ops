package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class DataQualitySqlCompilerTest {

    private final DataQualitySqlCompiler compiler = new DataQualitySqlCompiler();

    @Test
    void compilesTableAndColumnRulesWithDialectQuoting() {
        DataQualityParameters monitor = monitor("POSTGRESQL");
        monitor.setDatabase("warehouse");
        monitor.setTable("dim_order");
        monitor.setWhereClause("status = 'PAID'");

        DataQualityParameters.Rule rowCount = rule(DataQualityRuleType.TABLE_ROW_COUNT, null,
                DataQualityComparisonOperator.GT, "0");
        DataQualitySqlCompiler.CompiledRule compiled =
                compiler.compile(monitor, rowCount);
        assertEquals("SELECT COUNT(*) AS metric_value FROM \"warehouse\".\"dim_order\" WHERE (status = 'PAID')",
                compiled.getSql());
        assertEquals("> 0行", compiled.getExpectedValue());

        DataQualityParameters.Rule notNull = rule(DataQualityRuleType.COLUMN_NOT_NULL, "order_id",
                DataQualityComparisonOperator.GTE, "99.5");
        DataQualitySqlCompiler.CompiledRule columnCompiled = compiler.compile(monitor, notNull);
        assertTrue(columnCompiled.getSql().contains("\"order_id\" IS NOT NULL"));
        assertTrue(columnCompiled.getSql().contains("ROUND("));
        assertEquals("%", columnCompiled.getUnit());

        DataQualityParameters mysql = monitor("MYSQL");
        mysql.setDatabase("dw");
        mysql.setTable("dim_order");
        DataQualityParameters.Rule unique = rule(DataQualityRuleType.COLUMN_UNIQUE, "order_id",
                DataQualityComparisonOperator.EQ, "100");
        assertTrue(compiler.compile(mysql, unique).getSql().contains("`dw`.`dim_order`"));
    }

    @Test
    void compilesRangeAndEnumRulesAsZeroViolationCounts() {
        DataQualityParameters monitor = monitor("H2");
        monitor.setTable("dim_order");
        DataQualityParameters.Rule range = rule(DataQualityRuleType.COLUMN_RANGE, "amount",
                DataQualityComparisonOperator.EQ, "0");
        range.setThresholdEnd(new BigDecimal("100"));
        DataQualitySqlCompiler.CompiledRule rangeSql = compiler.compile(monitor, range);
        assertTrue(rangeSql.getSql().contains("\"amount\" < 0 OR \"amount\" > 100"));
        assertEquals("字段值位于 0 ~ 100", rangeSql.getExpectedValue());

        DataQualityParameters.Rule enumRule = rule(DataQualityRuleType.COLUMN_ENUM, "status",
                DataQualityComparisonOperator.EQ, "0");
        enumRule.setEnumValues(Arrays.asList("PAID", "O'PAID"));
        DataQualitySqlCompiler.CompiledRule enumSql = compiler.compile(monitor, enumRule);
        assertTrue(enumSql.getSql().contains("'PAID', 'O''PAID'"));
        assertEquals("字段值属于 [PAID, O'PAID]", enumSql.getExpectedValue());

        range.setThresholdEnd(new BigDecimal("-1"));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, range));
    }

    @Test
    void validatesCustomSqlAndWhereFragments() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setTable("dim_order");
        monitor.setWhereClause("status = 'PAID'");
        DataQualityParameters.Rule custom = rule(DataQualityRuleType.CUSTOM_SQL, "order_id",
                DataQualityComparisonOperator.EQ, "0");
        custom.setCustomSql("SELECT COUNT(*) AS metric_value FROM ${table} WHERE ${column} IS NULL AND ${where}");
        DataQualitySqlCompiler.CompiledRule compiled = compiler.compile(monitor, custom);
        assertTrue(compiled.getSql().contains("FROM `dim_order` WHERE `order_id` IS NULL AND status = 'PAID'"));

        custom.setCustomSql("DELETE FROM ${table}");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT 1; DROP TABLE ${table}");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT 1 -- comment");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT 1 # comment");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT * INTO OUTFILE '/tmp/x' FROM ${table}");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT 1 FROM ${table} UNION SELECT 1");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT 1 FROM ${table} FOR UPDATE");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));
        custom.setCustomSql("SELECT pg_sleep(1) AS metric_value FROM ${table}");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, custom));

        custom.setCustomSql("SELECT COUNT(*) AS metric_value FROM ${table} WHERE 'DELETE; UPDATE' = 'ok'");
        assertTrue(compiler.compile(monitor, custom).getSql().contains("'DELETE; UPDATE'"));

        DataQualityParameters quotedWhere = monitor("MYSQL");
        quotedWhere.setTable("dim_order");
        quotedWhere.setWhereClause("status = 'UPDATE' AND note = 'x;y'");
        DataQualityParameters.Rule quotedWhereRule = rule(DataQualityRuleType.TABLE_ROW_COUNT, null,
                DataQualityComparisonOperator.GT, "0");
        assertTrue(compiler.compile(quotedWhere, quotedWhereRule).getSql().contains("status = 'UPDATE'"));

        DataQualityParameters escapingEnum = monitor("MYSQL");
        DataQualityParameters.Rule enumRule = rule(DataQualityRuleType.COLUMN_ENUM, "status",
                DataQualityComparisonOperator.EQ, "0");
        enumRule.setEnumValues(Collections.singletonList("A' OR '1'='1"));
        assertTrue(compiler.compile(escapingEnum, enumRule).getSql().contains("'A'' OR ''1''=''1'"));
        enumRule.setEnumValues(Collections.singletonList("A\\' OR 1=1"));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(escapingEnum, enumRule));

        DataQualityParameters unbalancedWhere = monitor("MYSQL");
        unbalancedWhere.setTable("dim_order");
        unbalancedWhere.setWhereClause("status = 'PAID') OR (1=1");
        DataQualityParameters.Rule rowCountRule = rule(DataQualityRuleType.TABLE_ROW_COUNT, null,
                DataQualityComparisonOperator.GT, "0");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(unbalancedWhere, rowCountRule));

        DataQualityParameters unsafeWhere = monitor("MYSQL");
        unsafeWhere.setTable("dim_order");
        unsafeWhere.setWhereClause("status = 'PAID' OR 1=1; DELETE FROM x");
        DataQualityParameters.Rule rowCount = rule(DataQualityRuleType.TABLE_ROW_COUNT, null,
                DataQualityComparisonOperator.GT, "0");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(unsafeWhere, rowCount));
    }

    @Test
    void rejectsUnsafeIdentifiersAndMissingValues() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setTable("dim_order");
        DataQualityParameters.Rule rule = rule(DataQualityRuleType.COLUMN_NOT_NULL, "order_id; DROP TABLE x",
                DataQualityComparisonOperator.EQ, "1");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, rule));

        rule.setColumnName("order_id");
        rule.setThreshold(null);
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor, rule));
    }

    @Test
    void parametersValidateStructureAndDeclareDatasourceResource() {
        DataQualityParameters parameters = monitor("MYSQL");
        parameters.setDatasource(7);
        parameters.setTable("dim_order");
        parameters.setRules(Collections.singletonList(
                rule(DataQualityRuleType.TABLE_ROW_COUNT, null, DataQualityComparisonOperator.GT, "0")));

        assertTrue(parameters.checkParameters());
        ResourceParametersHelper resources = parameters.getResources();
        assertTrue(resources.getResourceMap(ResourceType.DATASOURCE).containsKey(7));

        parameters.setRules(Collections.singletonList(
                rule(DataQualityRuleType.CUSTOM_SQL, null, DataQualityComparisonOperator.EQ, "1")));
        assertFalse(parameters.checkParameters());
        parameters.setDatasource(0);
        assertFalse(parameters.checkParameters());
    }

    private static DataQualityParameters monitor(String type) {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setMonitorId(1L);
        parameters.setDatasource(1);
        parameters.setType(type);
        parameters.setTable("dim_order");
        return parameters;
    }

    private static DataQualityParameters.Rule rule(DataQualityRuleType type, String column,
                                                   DataQualityComparisonOperator operator, String threshold) {
        DataQualityParameters.Rule rule = new DataQualityParameters.Rule();
        rule.setRuleName(type.name());
        rule.setRuleType(type.name());
        rule.setColumnName(column);
        rule.setComparisonOperator(operator == null ? null : operator.name());
        rule.setThreshold(new BigDecimal(threshold));
        rule.setEnabled(true);
        return rule;
    }
}
