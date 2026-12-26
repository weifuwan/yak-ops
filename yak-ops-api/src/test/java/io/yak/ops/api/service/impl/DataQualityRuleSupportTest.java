package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.common.enums.DataQualityCompareMode;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityThresholdLevel;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.entity.enums.DimensionDataTypeEnum;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.plugin.task.dataquality.DataQualityParameters;
import io.yak.ops.spi.enums.DbType;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DataQualityRuleSupportTest {

    private final DataQualityRuleSupport support = new DataQualityRuleSupport();

    @Test
    void buildsTableLevelRuleWithNormalizedThresholds() {
        DataQualityRuleRequest request = baseRequest("TABLE_ROW_COUNT_FIXED");
        request.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, " 0 "),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0.0")));

        QualityRulePO rule = support.validateAndBuildRule(request, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        assertEquals("表行数-固定值", rule.getTemplateName());
        assertEquals(DataQualityRuleScope.TABLE, rule.getRuleScope());
        assertEquals(DataQualitySeverity.WEAK, rule.getSeverity());
        assertEquals("表行数-固定值 <=0 >0", rule.getThresholdSummary());
        assertNull(rule.getFieldName());
        assertEquals("owner-1", rule.getOwnerName());
        assertTrue(rule.getThresholdsJson().contains("\"RED\""));
        assertTrue(rule.getThresholdsJson().contains("\"LTE\""));
    }

    @Test
    void buildsColumnEnumRuleAndNormalizesEnumValues() {
        DataQualityRuleRequest request = baseRequest("COLUMN_ENUM_CHECK");
        request.setFieldName("status");
        request.setSeverity(DataQualitySeverity.STRONG);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("enumValues", "PAID, DONE，PAID");
        request.setParams(params);
        request.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")));

        QualityRulePO rule = support.validateAndBuildRule(request, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        assertEquals("status", rule.getFieldName());
        assertEquals(DataQualityRuleScope.COLUMN, rule.getRuleScope());
        assertEquals(DataQualitySeverity.STRONG, rule.getSeverity());
        Map<String, Object> parsed = support.parseParams(rule.getParamsJson());
        assertEquals(Arrays.asList("PAID", "DONE"), parsed.get("enumValues"));
    }

    @Test
    void rejectsInvalidTemplateFieldThresholdParamsAndWhere() {
        DataQualityRuleRequest unknownTemplate = baseRequest("UNKNOWN");
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(unknownTemplate,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest tableRuleWithField = baseRequest("TABLE_ROW_COUNT_FIXED");
        tableRuleWithField.setFieldName("status");
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(tableRuleWithField,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest nullCountWithoutField = baseRequest("COLUMN_NULL_COUNT_FIXED");
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(nullCountWithoutField,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest missingField = baseRequest("COLUMN_NULL_COUNT_FIXED");
        missingField.setFieldName("missing_column");
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(missingField,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest missingThreshold = baseRequest("TABLE_ROW_COUNT_FIXED");
        missingThreshold.setThresholds(Collections.singletonList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0")));
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(missingThreshold,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest invalidThresholdValue = baseRequest("TABLE_ROW_COUNT_FIXED");
        invalidThresholdValue.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "abc"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0")));
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(invalidThresholdValue,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest invalidRange = baseRequest("COLUMN_RANGE_CHECK");
        invalidRange.setFieldName("amount");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("min", "20");
        params.put("max", "10");
        invalidRange.setParams(params);
        invalidRange.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")));
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(invalidRange,
                published(), fields(), dataSource(), null, "owner", "tester"));

        DataQualityRuleRequest unsafeSql = baseRequest("CUSTOM_SQL");
        Map<String, Object> sqlParams = new LinkedHashMap<>();
        sqlParams.put("sql", "SELECT * FROM ${table}; DELETE FROM x");
        unsafeSql.setParams(sqlParams);
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(unsafeSql,
                published(), fields(), dataSource(), null, "owner", "tester"));

        assertThrows(ServiceException.class,
                () -> support.validateWhereClause(published(), dataSource(), "1 = 1; DROP TABLE x"));
    }

    @Test
    void validatesBusinessDateVariablesWithProbeDate() {
        support.validateWhereClause(published(), dataSource(),
                "stat_date = '${bizdate:yyyy-MM-dd}' AND dt = ${bizdate-1}");
        assertThrows(ServiceException.class, () -> support.validateWhereClause(
                published(), dataSource(), "stat_date = '${bizdate:dd/MM/yyyy}'"));
        assertThrows(ServiceException.class, () -> support.validateWhereClause(
                published(), dataSource(), "stat_date = ${unknown}"));

        DataQualityRuleRequest customSql = baseRequest("CUSTOM_SQL");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sql", "SELECT COUNT(*) FROM ${table} WHERE stat_date = '${bizdate:yyyy-MM-dd}'");
        customSql.setParams(params);
        customSql.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0")));
        QualityRulePO rule = support.validateAndBuildRule(customSql, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        assertNotNull(rule);
    }

    @Test
    void validatesRegexAndFreshnessFieldTypes() {
        DataQualityRuleRequest regex = baseRequest("COLUMN_REGEX_CHECK");
        regex.setFieldName("status");
        Map<String, Object> regexParams = new LinkedHashMap<>();
        regexParams.put("pattern", "^[A-Z]+$");
        regex.setParams(regexParams);
        regex.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")));
        QualityRulePO regexRule = support.validateAndBuildRule(regex, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        assertEquals(DataQualityRuleScope.COLUMN, regexRule.getRuleScope());

        DataQualityRuleRequest regexOnNumber = baseRequest("COLUMN_REGEX_CHECK");
        regexOnNumber.setFieldName("amount");
        regexOnNumber.setParams(regexParams);
        regexOnNumber.setThresholds(regex.getThresholds());
        ServiceException regexTypeError = assertThrows(ServiceException.class,
                () -> support.validateAndBuildRule(regexOnNumber, published(), fields(), dataSource(),
                        null, "owner-1", "tester"));
        assertTrue(regexTypeError.getMessage().contains("字符串类型字段"));

        DataQualityRuleRequest freshness = baseRequest("COLUMN_FRESHNESS_MINUTES");
        freshness.setFieldName("created_at");
        freshness.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "1440"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "1440")));
        QualityRulePO freshnessRule = support.validateAndBuildRule(freshness, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        assertEquals(DataQualityQualityDimension.TIMELINESS, freshnessRule.getQualityDimension());

        DataQualityRuleRequest freshnessOnString = baseRequest("COLUMN_FRESHNESS_MINUTES");
        freshnessOnString.setFieldName("status");
        freshnessOnString.setThresholds(freshness.getThresholds());
        ServiceException freshnessTypeError = assertThrows(ServiceException.class,
                () -> support.validateAndBuildRule(freshnessOnString, published(), fields(), dataSource(),
                        null, "owner-1", "tester"));
        assertTrue(freshnessTypeError.getMessage().contains("日期时间类型字段"));
    }

    @Test
    void buildsPeriodicCompareRuleForSupportedTemplates() {
        DataQualityRuleRequest request = baseRequest("TABLE_ROW_COUNT_FIXED");
        request.setCompareMode(DataQualityCompareMode.PERIOD_RATIO);
        request.setBaselineDays(7);
        request.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0")));
        QualityRulePO rule = support.validateAndBuildRule(request, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        assertEquals(DataQualityCompareMode.PERIOD_RATIO, rule.getCompareMode());
        assertEquals(Integer.valueOf(7), rule.getBaselineDays());
        assertTrue(rule.getThresholdSummary().startsWith("周期比率(表行数-固定值·前7天)"));

        DataQualityRuleRequest invalidDays = baseRequest("TABLE_ROW_COUNT_FIXED");
        invalidDays.setCompareMode(DataQualityCompareMode.PERIOD_DIFF);
        invalidDays.setBaselineDays(0);
        invalidDays.setThresholds(request.getThresholds());
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(invalidDays, published(),
                fields(), dataSource(), null, "owner-1", "tester"));
        invalidDays.setBaselineDays(91);
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(invalidDays, published(),
                fields(), dataSource(), null, "owner-1", "tester"));

        DataQualityRuleRequest unsupported = baseRequest("COLUMN_NULL_RATIO_FIXED");
        unsupported.setFieldName("status");
        unsupported.setCompareMode(DataQualityCompareMode.PERIOD_DIFF);
        unsupported.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")));
        ServiceException unsupportedError = assertThrows(ServiceException.class,
                () -> support.validateAndBuildRule(unsupported, published(), fields(), dataSource(), null,
                        "owner-1", "tester"));
        assertTrue(unsupportedError.getMessage().contains("不支持周期差值"));
    }

    @Test
    void buildsCompareTemplateRuleAndValidatesConfiguredDatasetReference() {
        DataQualityRuleRequest request = baseRequest("TABLE_ROW_COUNT_COMPARE_DIFF");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("compareDatasetName", "上期结果");
        request.setParams(params);
        request.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0")));
        QualityRulePO rule = support.validateAndBuildRule(request, published(), fields(), dataSource(), null,
                "owner-1", "tester");
        assertEquals("TABLE_ROW_COUNT_COMPARE_DIFF", rule.getTemplateCode());
        assertEquals("上期结果", support.parseParams(rule.getParamsJson()).get("compareDatasetName"));
        rule.setId(88L);

        DataQualityParameters.CompareDataset dataset = new DataQualityParameters.CompareDataset();
        dataset.setCompareName("上期结果");
        dataset.setDatabase("warehouse");
        dataset.setTable("dim_order_prev");
        dataset.setFilterCondition("stat_date = '${bizdate-1:yyyy-MM-dd}'");
        List<DataQualityParameters.CompareDataset> datasets = Collections.singletonList(dataset);
        support.validateMonitorRules(Collections.singletonList(rule), published(), dataSource(), "1 = 1",
                datasets);

        DataQualityParameters.CompareDataset other = new DataQualityParameters.CompareDataset();
        other.setCompareName("其他数据集");
        other.setDatabase("warehouse");
        other.setTable("dim_order_prev");
        assertThrows(ServiceException.class, () -> support.validateMonitorRules(
                Collections.singletonList(rule), published(), dataSource(), null,
                Collections.singletonList(other)));

        DataQualityRuleRequest missingParam = baseRequest("TABLE_ROW_COUNT_COMPARE_RATIO");
        missingParam.setThresholds(request.getThresholds());
        assertThrows(ServiceException.class, () -> support.validateAndBuildRule(missingParam, published(),
                fields(), dataSource(), null, "owner-1", "tester"));
    }

    @Test
    void buildsSkeletonSnapshotWithEnabledRules() {
        DataQualityRuleRequest request = baseRequest("TABLE_ROW_COUNT_FIXED");
        request.setThresholds(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0")));
        QualityRulePO rule = support.validateAndBuildRule(request, published(), fields(),
                dataSource(), null, "owner-1", "tester");
        rule.setId(101L);
        rule.setEnabled(false);

        io.yak.ops.dao.entity.QualityMonitorPO monitor = new io.yak.ops.dao.entity.QualityMonitorPO();
        monitor.setId(9L);
        monitor.setMonitorName("监控");
        monitor.setOwnerName("owner");
        monitor.setWhereClause("status = 'PAID'");
        monitor.setBlockPolicyJson("[\"STRONG:RED\"]");
        monitor.setAlertPolicyJson("[\"STRONG:RED\"]");
        String snapshot = support.buildSkeletonSnapshot(monitor, published(), dataSource(),
                Collections.singletonList(rule));
        assertNotNull(snapshot);
        assertTrue(snapshot.contains("\"monitorId\":9"));
        assertTrue(snapshot.contains("\"businessDate\":\"2026-01-01\""));
        assertTrue(snapshot.contains("\"templateCode\":\"TABLE_ROW_COUNT_FIXED\""));
        assertTrue(snapshot.contains("\"ruleId\":101"));
        assertTrue(snapshot.contains("\"enabled\":true"));
        assertTrue(snapshot.contains("status = 'PAID'"));
    }

    private static DataQualityRuleRequest baseRequest(String templateCode) {
        DataQualityRuleRequest request = new DataQualityRuleRequest();
        request.setDimensionTableId("table-1");
        request.setRuleName("规则-" + templateCode);
        request.setTemplateCode(templateCode);
        request.setEnabled(true);
        return request;
    }

    private static DataQualityRuleRequest.Threshold threshold(DataQualityThresholdLevel level,
                                                              DataQualityComparisonOperator operator,
                                                              String value) {
        DataQualityRuleRequest.Threshold threshold = new DataQualityRuleRequest.Threshold();
        threshold.setLevel(level);
        threshold.setOperator(operator);
        threshold.setValue(value);
        return threshold;
    }

    private static PublishedQualityTableRow published() {
        PublishedQualityTableRow row = new PublishedQualityTableRow();
        row.setDimensionTableId("table-1");
        row.setDimensionTableName("dim_order");
        row.setTableCnName("订单模型");
        row.setTableOwner("owner-1");
        row.setPublishId("publish-1");
        row.setDatasourceId(1);
        row.setDatasourceName("Doris");
        row.setDatabaseName("warehouse");
        row.setTargetTable("dim_order");
        return row;
    }

    private static DataSource dataSource() {
        DataSource dataSource = new DataSource();
        dataSource.setId(1);
        dataSource.setProjectCode(1001L);
        dataSource.setName("Doris");
        dataSource.setType(DbType.DORIS);
        return dataSource;
    }

    private static Map<String, DimensionTableFieldPO> fields() {
        DimensionTableFieldPO status = new DimensionTableFieldPO();
        status.setFieldName("status");
        status.setDataType(DimensionDataTypeEnum.VARCHAR);
        DimensionTableFieldPO amount = new DimensionTableFieldPO();
        amount.setFieldName("amount");
        amount.setDataType(DimensionDataTypeEnum.DECIMAL);
        DimensionTableFieldPO createdAt = new DimensionTableFieldPO();
        createdAt.setFieldName("created_at");
        createdAt.setDataType(DimensionDataTypeEnum.TIMESTAMP);
        Map<String, DimensionTableFieldPO> fields = new LinkedHashMap<>();
        fields.put("status", status);
        fields.put("amount", amount);
        fields.put("created_at", createdAt);
        return fields;
    }
}
