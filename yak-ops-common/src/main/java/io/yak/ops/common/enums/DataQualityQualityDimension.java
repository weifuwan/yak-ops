package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Quality dimension attached to templates, rules and results. */
public enum DataQualityQualityDimension {

    COMPLETENESS("完整性"),
    ACCURACY("准确性"),
    CONSISTENCY("一致性"),
    TIMELINESS("时效性"),
    UNIQUENESS("唯一性"),
    VALIDITY("有效性"),
    CUSTOM("自定义");

    @EnumValue
    private final String code = name();
    private final String label;

    DataQualityQualityDimension(String label) {
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static DataQualityQualityDimension fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String normalized = value.trim();
        for (DataQualityQualityDimension item : values()) {
            if (item.name().equalsIgnoreCase(normalized) || item.label.equals(normalized)) {
                return item;
            }
        }
        return null;
    }
}
