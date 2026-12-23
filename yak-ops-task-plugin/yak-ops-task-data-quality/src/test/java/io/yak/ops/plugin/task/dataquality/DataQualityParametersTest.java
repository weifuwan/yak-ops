package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityThresholdLevel;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.enums.ResourceType;

import java.util.Collections;

import org.junit.jupiter.api.Test;

class DataQualityParametersTest {

    @Test
    void parsesExecutionSnapshotAndDeclaresDatasourceResource() {
        String json = "{\"monitorId\":1,\"executionNo\":\"dq-1\",\"datasource\":2,\"type\":\"MYSQL\","
                + "\"table\":\"dim_order\",\"owner\":\"tester\","
                + "\"rules\":[{\"ruleId\":77,\"ruleName\":\"row count\","
                + "\"templateCode\":\"TABLE_ROW_COUNT_FIXED\",\"templateName\":\"表行数-固定值\","
                + "\"ruleScope\":\"TABLE\",\"thresholds\":["
                + "{\"level\":\"NORMAL\",\"operator\":\"GT\",\"value\":\"0\"},"
                + "{\"level\":\"RED\",\"operator\":\"LTE\",\"value\":\"0\"}],"
                + "\"params\":{},\"enabled\":true}]}";

        DataQualityParameters parameters = JSONUtils.parseObject(json, DataQualityParameters.class);

        assertNotNull(parameters);
        assertEquals("dq-1", parameters.getExecutionNo());
        assertEquals(77L, parameters.getRules().get(0).getRuleId().longValue());
        assertEquals(DataQualityThresholdLevel.NORMAL, parameters.getRules().get(0).getThresholds().get(0).getLevel());
        assertEquals(DataQualityComparisonOperator.GT,
                parameters.getRules().get(0).getThresholds().get(0).getOperator());
        assertTrue(parameters.checkParameters());
        assertEquals(Integer.valueOf(2), parameters.getResources().getResourceMap()
                .get(ResourceType.DATASOURCE).keySet().iterator().next());
    }

    @Test
    void rejectsInvalidRulesAndUnsafeTemplates() {
        DataQualityParameters parameters = validParameters();
        parameters.setType("UNKNOWN_DB");
        assertFalse(parameters.checkParameters());

        DataQualityParameters noRules = validParameters();
        noRules.setRules(Collections.emptyList());
        assertFalse(noRules.checkParameters());

        DataQualityParameters badRule = validParameters();
        DataQualityParameters.Rule rule = baseRule();
        rule.setRuleId(2L);
        rule.setTemplateCode("UNKNOWN");
        badRule.setRules(Collections.singletonList(rule));
        assertFalse(badRule.checkParameters());

        DataQualityParameters unsafeWhere = validParameters();
        unsafeWhere.setWhereClause("1 = 1; DROP TABLE dim_order");
        assertFalse(unsafeWhere.checkParameters());

        DataQualityParameters dateVariable = validParameters();
        dateVariable.setWhereClause("stat_date = '${bizdate:yyyy-MM-dd}'");
        assertFalse(dateVariable.checkParameters());
        dateVariable.setBusinessDate("2026-12-21");
        assertTrue(dateVariable.checkParameters());
        dateVariable.setBusinessDate("2026/12/21");
        assertFalse(dateVariable.checkParameters());
    }

    @Test
    void acceptsReferenceOnlyWorkflowTaskParamsButRejectsInvalidMonitorId() {
        DataQualityParameters referenceOnly = JSONUtils.parseObject(
                "{\"monitorId\":5}", DataQualityParameters.class);
        assertNotNull(referenceOnly);
        assertTrue(referenceOnly.isReferenceOnly());
        assertTrue(referenceOnly.checkParameters());

        DataQualityParameters missingMonitor = JSONUtils.parseObject(
                "{\"monitorId\":0}", DataQualityParameters.class);
        assertNotNull(missingMonitor);
        assertFalse(missingMonitor.checkParameters());
    }

    private static DataQualityParameters validParameters() {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setMonitorId(1L);
        parameters.setDatasource(1);
        parameters.setType("MYSQL");
        parameters.setTable("dim_order");
        parameters.setRules(Collections.singletonList(baseRule()));
        return parameters;
    }

    private static DataQualityParameters.Rule baseRule() {
        DataQualityParameters.Rule rule = new DataQualityParameters.Rule();
        rule.setRuleId(1L);
        rule.setRuleName("row count");
        rule.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        rule.setTemplateName("表行数-固定值");
        rule.setRuleScope("TABLE");
        rule.setSeverity("WEAK");
        rule.setThresholds(Collections.singletonList(new DataQualityParameters.Threshold()));
        rule.setParams(Collections.emptyMap());
        rule.setEnabled(true);
        return rule;
    }
}
