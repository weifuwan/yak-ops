package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Whether a monitor is triggered manually or by a schedule. */
public enum DataQualityRunMode {

    MANUAL,
    SCHEDULE;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualityRunMode fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityRunMode item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
