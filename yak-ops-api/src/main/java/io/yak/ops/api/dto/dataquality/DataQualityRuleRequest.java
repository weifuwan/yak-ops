package io.yak.ops.api.dto.dataquality;

import io.yak.ops.common.enums.DataQualityCompareMode;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityThresholdLevel;

import java.util.List;
import java.util.Map;

import lombok.Data;

/** Create/update payload for a standalone quality rule. */
@Data
public class DataQualityRuleRequest {

    private String dimensionTableId;
    private String fieldName;
    private String ruleName;
    private String templateCode;
    private DataQualityQualityDimension qualityDimension;
    private DataQualitySeverity severity;
    private DataQualityCompareMode compareMode;
    private Integer baselineDays;
    private List<Threshold> thresholds;
    private Map<String, Object> params;
    private String description;
    private Boolean enabled;
    private String owner;

    @Data
    public static class Threshold {

        private DataQualityThresholdLevel level;
        private DataQualityComparisonOperator operator;
        private String value;
    }
}
