package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Built-in quality rule types supported by the Worker plugin. */
public enum DataQualityRuleType {

    TABLE_ROW_COUNT(DataQualityRuleScope.TABLE, "完整性", "行"),
    COLUMN_NOT_NULL(DataQualityRuleScope.COLUMN, "完整性", "%"),
    COLUMN_UNIQUE(DataQualityRuleScope.COLUMN, "唯一性", "%"),
    COLUMN_RANGE(DataQualityRuleScope.COLUMN, "有效性", "条"),
    COLUMN_ENUM(DataQualityRuleScope.COLUMN, "准确性", "条"),
    CUSTOM_SQL(DataQualityRuleScope.TABLE, "自定义", null);

    @EnumValue
    private final String code = name();
    private final DataQualityRuleScope scope;
    private final String dimension;
    private final String unit;

    DataQualityRuleType(DataQualityRuleScope scope, String dimension, String unit) {
        this.scope = scope;
        this.dimension = dimension;
        this.unit = unit;
    }

    public String getCode() {
        return code;
    }

    public DataQualityRuleScope getScope() {
        return scope;
    }

    public String getDimension() {
        return dimension;
    }

    public String getUnit() {
        return unit;
    }

    public static DataQualityRuleType fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityRuleType item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
