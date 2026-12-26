package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Threshold grade configured on a quality rule. */
public enum DataQualityThresholdLevel {

    NORMAL,
    ORANGE,
    RED;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public DataQualityCheckResult toCheckResult() {
        if (this == ORANGE) {
            return DataQualityCheckResult.ORANGE;
        }
        if (this == RED) {
            return DataQualityCheckResult.RED;
        }
        return DataQualityCheckResult.PASSED;
    }

    public static DataQualityThresholdLevel fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityThresholdLevel item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
