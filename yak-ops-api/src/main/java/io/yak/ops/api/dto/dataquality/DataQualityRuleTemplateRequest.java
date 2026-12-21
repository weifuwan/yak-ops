package io.yak.ops.api.dto.dataquality;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.math.BigDecimal;
import java.util.List;

import lombok.Data;

/** Custom data quality rule template create/update payload. */
@Data
public class DataQualityRuleTemplateRequest {

    private String templateCode;
    private String templateName;
    private String description;
    private DataQualityRuleType ruleType;
    private DataQualityRuleScope ruleScope;
    private String qualityDimension;
    private Long folderId;
    private Boolean enabled;
    private Integer sortOrder;
    private DataQualityComparisonOperator comparisonOperator;
    private BigDecimal threshold;
    private BigDecimal thresholdEnd;
    private List<String> enumValues;
    private String customSql;
}
