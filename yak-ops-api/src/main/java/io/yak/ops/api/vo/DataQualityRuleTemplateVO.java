package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityRuleTemplateVO {

    private Long id;
    private String templateCode;
    private String templateName;
    private String description;
    private DataQualityRuleType ruleType;
    private DataQualityRuleScope ruleScope;
    private String qualityDimension;
    private Boolean builtin;
    private Boolean enabled;
    private Integer sortOrder;
    private Long folderId;
    private String folderName;
    private DataQualityComparisonOperator comparisonOperator;
    private BigDecimal threshold;
    private BigDecimal thresholdEnd;
    private List<String> enumValues;
    private String customSql;
    private String createdBy;
    private Date createTime;
    private Date updateTime;
}
