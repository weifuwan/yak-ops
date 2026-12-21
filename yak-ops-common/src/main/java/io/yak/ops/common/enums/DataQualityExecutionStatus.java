package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Persisted execution status for a quality check run. */
public enum DataQualityExecutionStatus {

    WAITING,
    RUNNING,
    SUCCESS,
    FAILED,
    CANCELED;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public boolean isActive() {
        return this == WAITING || this == RUNNING;
    }

    public static DataQualityExecutionStatus fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityExecutionStatus item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
