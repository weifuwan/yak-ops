package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Whether a quality rule evaluates a whole table or one column. */
public enum DataQualityRuleScope {

    TABLE,
    COLUMN;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualityRuleScope fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityRuleScope item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
