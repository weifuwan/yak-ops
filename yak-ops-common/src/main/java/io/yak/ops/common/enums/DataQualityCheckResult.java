package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Graded result of one quality rule or a complete quality execution. */
public enum DataQualityCheckResult {

    PASSED,
    ORANGE,
    RED,
    CHECK_FAILED,
    RUNNING,
    NOT_RUN;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public boolean isProblem() {
        return this == ORANGE || this == RED || this == CHECK_FAILED;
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
