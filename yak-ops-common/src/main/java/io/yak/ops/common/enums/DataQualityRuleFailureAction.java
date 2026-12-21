package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Controls whether subsequent rules run after a non-passed rule. */
public enum DataQualityRuleFailureAction {

    CONTINUE,
    STOP;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualityRuleFailureAction fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityRuleFailureAction item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
