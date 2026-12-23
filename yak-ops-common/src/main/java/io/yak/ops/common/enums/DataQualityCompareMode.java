package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** How a quality metric is compared to a fixed threshold, a period baseline or a compare dataset. */
public enum DataQualityCompareMode {

    FIXED,
    PERIOD_DIFF,
    PERIOD_RATIO;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public static DataQualityCompareMode fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        for (DataQualityCompareMode item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return null;
    }
}