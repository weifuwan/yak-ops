package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Handling status for one quality rule execution issue. */
public enum DataQualityHandleStatus {

    NONE,
    UNHANDLED,
    HANDLED;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualityHandleStatus fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityHandleStatus item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }

    public static DataQualityHandleStatus fromCheckResult(DataQualityCheckResult result) {
        return result != null && result.isProblem() ? UNHANDLED : NONE;
    }
}
