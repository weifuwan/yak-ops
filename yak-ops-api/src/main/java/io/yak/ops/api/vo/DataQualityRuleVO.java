package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCompareMode;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import lombok.Data;

@Data
public class DataQualityRuleVO {

    private Long id;
    private String dimensionTableId;
    private String fieldName;
    private String ruleName;
    private String templateCode;
    private String templateName;
    private String templateCategory;
    private DataQualityRuleScope ruleScope;
    private DataQualityQualityDimension qualityDimension;
    private String qualityDimensionLabel;
    private DataQualitySeverity severity;
    private DataQualityCompareMode compareMode;
    private Integer baselineDays;
    private List<DataQualityRuleThresholdVO> thresholds;
    private String thresholdSummary;
    private Map<String, Object> params;
    private String description;
    private Boolean enabled;
    private String configSource;
    private String ownerName;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private String tableCnName;
    private String publishId;
    private Date createTime;
    private Date updateTime;
    private List<DataQualityTagVO> tags = new ArrayList<>();
}
