package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityThresholdLevel;

import lombok.Data;

/** One threshold grade condition returned to the browser. */
@Data
public class DataQualityRuleThresholdVO {

    private DataQualityThresholdLevel level;
    private DataQualityComparisonOperator operator;
    private String value;
    private String operatorSymbol;
}
