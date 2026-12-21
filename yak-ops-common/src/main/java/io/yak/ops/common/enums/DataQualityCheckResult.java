package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Result of one quality rule or of a complete execution. */
public enum DataQualityCheckResult {

    PASSED,
    NOT_PASSED,
    ERROR,
    RUNNING,
    NOT_RUN;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public boolean isFailure() {
        return this == NOT_PASSED || this == ERROR;
    }

    public static DataQualityCheckResult fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityCheckResult item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
