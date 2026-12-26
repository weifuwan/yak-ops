package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Strong rules can trigger blocking policies; weak rules only alert. */
public enum DataQualitySeverity {

    STRONG,
    WEAK;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualitySeverity fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualitySeverity item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}
