package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Policy action derived for one rule result or an execution. */
public enum DataQualityIssueDisposition {

    NONE,
    ALERT,
    BLOCK,
    BLOCK_AND_ALERT;

    @EnumValue
    private final String code = name();

    public String getCode() {
        return code;
    }

    public DataQualityIssueDisposition combine(boolean block, boolean alert) {
        if (block && alert) {
            return BLOCK_AND_ALERT;
        }
        if (block) {
            return BLOCK;
        }
        if (alert) {
            return ALERT;
        }
        return NONE;
    }

    public boolean hasAlert() {
        return this == ALERT || this == BLOCK_AND_ALERT;
    }

    public boolean hasBlock() {
        return this == BLOCK || this == BLOCK_AND_ALERT;
    }

    public static DataQualityIssueDisposition fromCode(String value) {
        if (value == null || value.trim().isEmpty()) {
            return NONE;
        }
        for (DataQualityIssueDisposition item : values()) {
            if (item.name().equalsIgnoreCase(value.trim())) {
                return item;
            }
        }
        return NONE;
    }
}
