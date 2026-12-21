package io.yak.ops.plugin.task.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.yak.ops.common.utils.JSONUtils;

import org.junit.jupiter.api.Test;

class DataQualityParametersTest {

    @Test
    void parsesFrozenSnapshotRuleIdFromMonitorRuleVo() {
        String json = "{\"monitorId\":1,\"datasource\":2,\"type\":\"MYSQL\",\"table\":\"dim_order\","
                + "\"rules\":[{\"id\":77,\"ruleName\":\"row count\",\"ruleType\":\"TABLE_ROW_COUNT\","
                + "\"comparisonOperator\":\"GT\",\"threshold\":0,\"enabled\":true}]}";

        DataQualityParameters parameters = JSONUtils.parseObject(json, DataQualityParameters.class);

        assertNotNull(parameters);
        assertNotNull(parameters.getRules());
        assertEquals(77L, parameters.getRules().get(0).getRuleId().longValue());
    }
}
