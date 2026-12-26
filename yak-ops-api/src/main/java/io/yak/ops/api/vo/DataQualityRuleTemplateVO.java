package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityThresholdLevel;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityRuleTemplateVO {

    private String code;
    private String name;
    private String category;
    private DataQualityQualityDimension qualityDimension;
    private String qualityDimensionLabel;
    private DataQualityRuleScope ruleScope;
    private long ruleCount;
    private String description;
    private String unit;
    private Boolean supportsHistoricalBaseline;
    private List<ParamVO> params = new ArrayList<>();
    private List<ThresholdVO> defaultThresholds = new ArrayList<>();

    @Data
    public static class ParamVO {

        private String key;
        private String label;
        private String type;
        private Boolean required;
        private String placeholder;
        private String defaultValue;
    }

    @Data
    public static class ThresholdVO {

        private DataQualityThresholdLevel level;
        private DataQualityComparisonOperator operator;
        private String operatorSymbol;
        private String value;
    }
}
