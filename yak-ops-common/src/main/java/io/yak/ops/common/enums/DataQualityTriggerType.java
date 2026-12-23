package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** How a quality execution is triggered. */
public enum DataQualityTriggerType {

    MANUAL,
    WORKFLOW_TASK;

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
