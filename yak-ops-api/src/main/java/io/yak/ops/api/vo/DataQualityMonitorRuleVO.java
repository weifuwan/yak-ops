package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.math.BigDecimal;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityMonitorRuleVO {

    private Long id;
    private Long templateId;
    private String templateCode;
    private String ruleName;
    private DataQualityRuleType ruleType;
    private DataQualityRuleScope ruleScope;
    private String qualityDimension;
    private String columnName;
    private DataQualityComparisonOperator comparisonOperator;
    private BigDecimal threshold;
    private BigDecimal thresholdEnd;
    private List<String> enumValues;
    private String customSql;
    private Boolean enabled;
    private Integer sortOrder;
}
