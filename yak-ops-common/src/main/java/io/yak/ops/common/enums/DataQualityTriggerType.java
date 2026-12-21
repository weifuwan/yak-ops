package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** How a quality execution was triggered. */
public enum DataQualityTriggerType {

    MANUAL,
    SCHEDULE,
    WORKFLOW;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualityTriggerType fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityTriggerType item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
