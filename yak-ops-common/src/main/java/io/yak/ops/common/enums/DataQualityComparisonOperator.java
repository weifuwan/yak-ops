package io.yak.ops.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;

/** Comparison operators available to quality metric thresholds. */
public enum DataQualityComparisonOperator {

    GT(">"),
    GTE(">="),
    EQ("="),
    LTE("<="),
    LT("<"),
    BETWEEN("BETWEEN");

    @EnumValue
    private final String code = name();
    private final String symbol;

    DataQualityComparisonOperator(String symbol) {
        this.symbol = symbol;
    }

    public String getCode() {
        return code;
    }

    public String getSymbol() {
        return symbol;
    }

    public static DataQualityComparisonOperator fromValue(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String normalized = value.trim();
        for (DataQualityComparisonOperator item : values()) {
            if (item.name().equalsIgnoreCase(normalized) || item.symbol.equalsIgnoreCase(normalized)) {
                return item;
            }
        }
        return null;
    }
}
