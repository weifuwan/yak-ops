package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityRuleScope;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DataQualitySqlCompilerTest {

    private final DataQualitySqlCompiler compiler = new DataQualitySqlCompiler();

    @Test
    void compilesBasicTableAndColumnTemplatesWithWhereScope() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setWhereClause("status = 'PAID'");

        DataQualitySqlCompiler.CompiledRule rowCount = compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_FIXED", null, null));
        assertTrue(rowCount.getSql().contains("SELECT COUNT(*) AS metric_value FROM `warehouse`.`dim_order`"));
        assertTrue(rowCount.getSql().contains("WHERE (status = 'PAID')"));

        DataQualitySqlCompiler.CompiledRule nullCount = compiler.compile(monitor,
                rule("COLUMN_NULL_COUNT_FIXED", "amount", null));
        assertTrue(nullCount.getSql().contains("`amount` IS NULL"));
        assertTrue(nullCount.getSql().contains("WHERE (status = 'PAID') AND (`amount` IS NULL)"));

        DataQualitySqlCompiler.CompiledRule duplicates = compiler.compile(monitor,
                rule("COLUMN_DUPLICATE_COUNT_FIXED", "order_id", null));
        assertTrue(duplicates.getSql()
                .contains("SELECT COUNT(`order_id`) - COUNT(DISTINCT `order_id`) AS metric_value"));
    }

    @Test
    void compilesRangeAndEnumParams() {
        Map<String, Object> rangeParams = new HashMap<>();
        rangeParams.put("min", "0");
        rangeParams.put("max", "100");
        DataQualitySqlCompiler.CompiledRule range = compiler.compile(monitor("DORIS"),
                rule("COLUMN_RANGE_CHECK", "amount", rangeParams));
        assertTrue(range.getSql().contains("`amount` IS NOT NULL AND (`amount` < 0 OR `amount` > 100)"));
        assertTrue(range.getSql().contains("FROM `warehouse`.`dim_order`"));

        Map<String, Object> enumParams = new HashMap<>();
        enumParams.put("enumValues", Arrays.asList("PAID", "DONE"));
        DataQualitySqlCompiler.CompiledRule enumRule = compiler.compile(monitor("POSTGRESQL"),
                rule("COLUMN_ENUM_CHECK", "status", enumParams));
        assertTrue(enumRule.getSql().contains("\"status\" NOT IN ('PAID', 'DONE')"));
    }

    @Test
    void compilesCustomSqlWithTableAndWhereSubstitution() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setWhereClause("amount > 0");
        Map<String, Object> params = new HashMap<>();
        params.put("sql", "SELECT COUNT(*) FROM ${table} WHERE ${where}");
        DataQualitySqlCompiler.CompiledRule custom = compiler.compile(monitor,
                rule("CUSTOM_SQL", null, params));
        assertTrue(custom.getSql().contains("`warehouse`.`dim_order`"));
        assertTrue(custom.getSql().contains("amount > 0"));
    }

    @Test
    void rejectsUnsafeIdentifiersWhereAndCustomSql() {
        DataQualityParameters monitor = monitor("MYSQL");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor,
                rule("COLUMN_NULL_COUNT_FIXED", "amount; DROP TABLE x", null)));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_FIXED", "amount", null)));
        Map<String, Object> params = new HashMap<>();
        params.put("sql", "SELECT * FROM ${table}; DELETE FROM x");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(monitor, rule("CUSTOM_SQL", null, params)));

        DataQualityParameters badWhere = monitor("MYSQL");
        badWhere.setWhereClause("1 = 1; DROP TABLE dim_order");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(badWhere, rule("TABLE_ROW_COUNT_FIXED", null, null)));
    }

    @Test
    void validatesRangeAndEnumParams() {
        Map<String, Object> badRange = new HashMap<>();
        badRange.put("min", "20");
        badRange.put("max", "10");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor("MYSQL"),
                rule("COLUMN_RANGE_CHECK", "amount", badRange)));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor("MYSQL"),
                rule("COLUMN_RANGE_CHECK", "amount", Collections.emptyMap())));
        Map<String, Object> badEnum = new HashMap<>();
        badEnum.put("enumValues", Collections.emptyList());
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor("MYSQL"),
                rule("COLUMN_ENUM_CHECK", "status", badEnum)));
    }

    @Test
    void compilesDateVariablesInWhereAndCustomSql() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setBusinessDate("2026-12-21");
        monitor.setWhereClause("stat_date = '${bizdate:yyyy-MM-dd}' AND dt = ${bizdate-1}");
        DataQualitySqlCompiler.CompiledRule rowCount = compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_FIXED", null, null));
        assertTrue(rowCount.getSql().contains("stat_date = '2026-12-21' AND dt = 20261220"));

        Map<String, Object> params = new HashMap<>();
        params.put("sql", "SELECT COUNT(*) FROM ${table} WHERE ${where} AND biz = '${bizdate+1:yyyy/MM/dd}'");
        DataQualitySqlCompiler.CompiledRule custom = compiler.compile(monitor,
                rule("CUSTOM_SQL", null, params));
        assertTrue(custom.getSql().contains("stat_date = '2026-12-21' AND dt = 20261220"));
        assertTrue(custom.getSql().contains("biz = '2026/12/22'"));
    }

    @Test
    void rejectsInvalidDateVariablesFormatsAndMissingBusinessDate() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setWhereClause("stat_date = '${bizdate:yyyy-MM-dd}'");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(monitor, rule("TABLE_ROW_COUNT_FIXED", null, null)));

        DataQualityParameters unknown = monitor("MYSQL");
        unknown.setBusinessDate("2026-12-21");
        unknown.setWhereClause("stat_date = ${unknown}");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(unknown, rule("TABLE_ROW_COUNT_FIXED", null, null)));

        DataQualityParameters badFormat = monitor("MYSQL");
        badFormat.setBusinessDate("2026-12-21");
        badFormat.setWhereClause("stat_date = '${bizdate:dd/MM/yyyy}'");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(badFormat, rule("TABLE_ROW_COUNT_FIXED", null, null)));

        DataQualityParameters badDate = monitor("MYSQL");
        badDate.setBusinessDate("2026/12/21");
        badDate.setWhereClause("stat_date = '${bizdate}'");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(badDate, rule("TABLE_ROW_COUNT_FIXED", null, null)));
    }

    @Test
    void compilesRatioUniquenessAndStatisticTemplates() {
        DataQualityParameters monitor = monitor("POSTGRESQL");
        assertTrue(compiler.compile(monitor, rule("COLUMN_NULL_RATIO_FIXED", "status", null)).getSql()
                .contains("SUM(CASE WHEN \"status\" IS NULL THEN 1 ELSE 0 END), 0) * 1.0 / COUNT(*)"));
        assertTrue(compiler.compile(monitor, rule("COLUMN_DUPLICATE_RATIO_FIXED", "status", null)).getSql()
                .contains("(COUNT(\"status\") - COUNT(DISTINCT \"status\")) * 1.0 / COUNT(\"status\")"));
        assertTrue(compiler.compile(monitor, rule("COLUMN_UNIQUE_COUNT_FIXED", "status", null)).getSql()
                .contains("SELECT COUNT(DISTINCT \"status\") AS metric_value"));
        assertTrue(compiler.compile(monitor, rule("COLUMN_SUM_FIXED", "amount", null)).getSql()
                .contains("SELECT COALESCE(SUM(\"amount\"), 0) AS metric_value"));
        assertTrue(compiler.compile(monitor, rule("COLUMN_AVG_FIXED", "amount", null)).getSql()
                .contains("SELECT COALESCE(AVG(\"amount\"), 0) AS metric_value"));
    }

    @Test
    void compilesRegexTemplatesAcrossDialectsAndEscapesLiterals() {
        Map<String, Object> params = new HashMap<>();
        params.put("pattern", "^[A-Z0-9_-]+$");
        assertTrue(compiler.compile(monitor("MYSQL"), rule("COLUMN_REGEX_CHECK", "status", params))
                .getSql().contains("`status` IS NOT NULL AND `status` NOT REGEXP '^[A-Z0-9_-]+$'"));
        assertTrue(compiler.compile(monitor("DORIS"), rule("COLUMN_REGEX_CHECK", "status", params))
                .getSql().contains("`status` IS NOT NULL AND `status` NOT REGEXP '^[A-Z0-9_-]+$'"));
        assertTrue(compiler.compile(monitor("POSTGRESQL"), rule("COLUMN_REGEX_CHECK", "status", params))
                .getSql().contains("\"status\" IS NOT NULL AND \"status\" !~ '^[A-Z0-9_-]+$'"));
        assertTrue(compiler.compile(monitor("H2"), rule("COLUMN_REGEX_CHECK", "status", params))
                .getSql().contains("\"status\" IS NOT NULL AND \"status\" NOT REGEXP '^[A-Z0-9_-]+$'"));

        Map<String, Object> quoteAndBackslash = new HashMap<>();
        quoteAndBackslash.put("pattern", "^[A-Z']\\d+$");
        assertTrue(compiler.compile(monitor("MYSQL"), rule("COLUMN_REGEX_CHECK", "status", quoteAndBackslash))
                .getSql().contains("'^[A-Z'']\\\\d+$'"));
        assertTrue(compiler.compile(monitor("POSTGRESQL"),
                rule("COLUMN_REGEX_CHECK", "status", quoteAndBackslash))
                .getSql().contains("'^[A-Z'']\\d+$'"));
    }

    @Test
    void compilesFreshnessTemplatesAcrossDialects() {
        assertTrue(compiler.compile(monitor("MYSQL"), rule("COLUMN_FRESHNESS_MINUTES", "created_at", null))
                .getSql().contains("SELECT TIMESTAMPDIFF(MINUTE, MAX(`created_at`), NOW()) AS metric_value"));
        assertTrue(compiler.compile(monitor("DORIS"), rule("COLUMN_FRESHNESS_MINUTES", "created_at", null))
                .getSql().contains("SELECT TIMESTAMPDIFF(MINUTE, MAX(`created_at`), NOW()) AS metric_value"));
        assertTrue(compiler.compile(monitor("POSTGRESQL"), rule("COLUMN_FRESHNESS_MINUTES", "created_at", null))
                .getSql().contains(
                        "SELECT EXTRACT(EPOCH FROM (CURRENT_TIMESTAMP - MAX(\"created_at\"))) / 60.0 AS metric_value"));
        assertTrue(compiler.compile(monitor("H2"), rule("COLUMN_FRESHNESS_MINUTES", "created_at", null))
                .getSql().contains(
                        "SELECT DATEDIFF('MINUTE', MAX(\"created_at\"), CURRENT_TIMESTAMP) AS metric_value"));
    }

    @Test
    void rejectsUnsupportedRegexAndFreshnessDialectsAndInvalidParams() {
        Map<String, Object> params = new HashMap<>();
        params.put("pattern", "^[A-Z]+$");
        IllegalArgumentException regexDialect = assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(monitor("SQLSERVER"), rule("COLUMN_REGEX_CHECK", "status", params)));
        assertTrue(regexDialect.getMessage().contains("暂不支持正则表达式校验"));
        IllegalArgumentException freshnessDialect = assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(monitor("ORACLE"), rule("COLUMN_FRESHNESS_MINUTES", "created_at", null)));
        assertTrue(freshnessDialect.getMessage().contains("暂不支持数据新鲜度校验"));

        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(monitor("MYSQL"), rule("COLUMN_REGEX_CHECK", "status", null)));
        Map<String, Object> controlChar = new HashMap<>();
        controlChar.put("pattern", "^[A-Z]+\n$");
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile(monitor("MYSQL"), rule("COLUMN_REGEX_CHECK", "status", controlChar)));
    }

    @Test
    void compilesCompareTemplatesWithTargetAndDatasetFilters() {
        DataQualityParameters monitor = monitor("MYSQL");
        monitor.setBusinessDate("2026-12-21");
        monitor.setWhereClause("stat_date = '${bizdate:yyyy-MM-dd}'");
        DataQualityParameters.CompareDataset dataset = new DataQualityParameters.CompareDataset();
        dataset.setCompareName("上期结果");
        dataset.setDatabase("warehouse");
        dataset.setTable("dim_order_prev");
        dataset.setFilterCondition("stat_date = '${bizdate-1:yyyy-MM-dd}'");
        monitor.setCompareDatasets(Collections.singletonList(dataset));
        Map<String, Object> params = new HashMap<>();
        params.put("compareDatasetName", "上期结果");

        DataQualitySqlCompiler.CompiledRule diff = compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_COMPARE_DIFF", null, params));
        assertTrue(diff.getSql().contains(
                "SELECT COUNT(*) AS metric_value FROM `warehouse`.`dim_order` WHERE (stat_date = '2026-12-21')"));
        assertNotNull(diff.getCompareSql());
        assertTrue(diff.getCompareSql().contains(
                "SELECT COUNT(*) AS metric_value FROM `warehouse`.`dim_order_prev` WHERE (stat_date = '2026-12-20')"));
        assertNull(diff.getUnit());

        DataQualitySqlCompiler.CompiledRule ratio = compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_COMPARE_RATIO", null, params));
        assertNotNull(ratio.getCompareSql());
        assertTrue(ratio.getCompareSql().contains("FROM `warehouse`.`dim_order_prev`"));
    }

    @Test
    void rejectsInvalidCompareTemplateReferencesAndFilters() {
        DataQualityParameters monitor = monitor("MYSQL");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_COMPARE_DIFF", null, null)));
        Map<String, Object> params = new HashMap<>();
        params.put("compareDatasetName", "missing");
        monitor.setCompareDatasets(Collections.emptyList());
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_COMPARE_DIFF", null, params)));

        DataQualityParameters.CompareDataset dataset = new DataQualityParameters.CompareDataset();
        dataset.setCompareName("missing");
        dataset.setDatabase("warehouse");
        dataset.setTable("dim_order_prev");
        monitor.setCompareDatasets(Collections.singletonList(dataset));
        assertNotNull(compiler.compile(monitor, rule("TABLE_ROW_COUNT_COMPARE_DIFF", null, params))
                .getCompareSql());

        dataset.setFilterCondition("1 = 1; DROP TABLE dim_order");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_COMPARE_DIFF", null, params)));
        dataset.setFilterCondition(null);
        dataset.setTable("dim_order_prev; DROP TABLE x");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(monitor,
                rule("TABLE_ROW_COUNT_COMPARE_DIFF", null, params)));
    }

    @Test
    void catalogExposesHistoricalBaselineSupport() {
        assertTrue(DataQualityTemplateCatalog.supportsHistoricalBaseline("TABLE_ROW_COUNT_FIXED"));
        assertTrue(DataQualityTemplateCatalog.supportsHistoricalBaseline("COLUMN_NULL_COUNT_FIXED"));
        assertTrue(DataQualityTemplateCatalog.supportsHistoricalBaseline("COLUMN_UNIQUE_COUNT_FIXED"));
        assertFalse(DataQualityTemplateCatalog.supportsHistoricalBaseline("COLUMN_NULL_RATIO_FIXED"));
        assertFalse(DataQualityTemplateCatalog.supportsHistoricalBaseline("COLUMN_FRESHNESS_MINUTES"));
        assertFalse(DataQualityTemplateCatalog.supportsHistoricalBaseline("TABLE_ROW_COUNT_COMPARE_DIFF"));
        assertTrue(DataQualityTemplateCatalog.get("TABLE_ROW_COUNT_FIXED").isSupportsHistoricalBaseline());
        assertFalse(DataQualityTemplateCatalog.get("TABLE_ROW_COUNT_COMPARE_RATIO")
                .isSupportsHistoricalBaseline());
    }

    @Test
    void catalogExposesExpectedBasicTemplates() {
        List<DataQualityTemplateCatalog.Template> templates = DataQualityTemplateCatalog.list();
        assertFalse(templates.isEmpty());
        assertTrue(templates.stream().anyMatch(item -> "TABLE_ROW_COUNT_FIXED".equals(item.getCode())));
        assertTrue(templates.stream().anyMatch(item -> "COLUMN_NULL_COUNT_FIXED".equals(item.getCode())));
        assertTrue(templates.stream().anyMatch(item -> "CUSTOM_SQL".equals(item.getCode())));
        assertTrue(templates.stream().anyMatch(item -> "COLUMN_REGEX_CHECK".equals(item.getCode())));
        assertTrue(templates.stream().anyMatch(item -> "COLUMN_FRESHNESS_MINUTES".equals(item.getCode())));
        DataQualityTemplateCatalog.Template nullTemplate = DataQualityTemplateCatalog.get("COLUMN_NULL_COUNT_FIXED");
        assertTrue(nullTemplate.getScope() == DataQualityRuleScope.COLUMN);
        assertFalse(nullTemplate.getDefaultThresholds().isEmpty());
    }

    private static DataQualityParameters monitor(String type) {
        DataQualityParameters monitor = new DataQualityParameters();
        monitor.setMonitorId(1L);
        monitor.setMonitorName("monitor");
        monitor.setDatasource(1);
        monitor.setType(type);
        monitor.setDatabase("warehouse");
        monitor.setTable("dim_order");
        return monitor;
    }

    private static DataQualityParameters.Rule rule(String templateCode, String fieldName,
                                                   Map<String, Object> params) {
        DataQualityTemplateCatalog.Template template = DataQualityTemplateCatalog.get(templateCode);
        DataQualityParameters.Rule rule = new DataQualityParameters.Rule();
        rule.setRuleId(1L);
        rule.setRuleName(template == null ? templateCode : template.getName());
        rule.setTemplateCode(templateCode);
        rule.setRuleScope(template == null ? DataQualityRuleScope.TABLE.name() : template.getScope().name());
        rule.setFieldName(fieldName);
        rule.setParams(params == null ? new LinkedHashMap<>() : params);
        rule.setEnabled(true);
        return rule;
    }
}
