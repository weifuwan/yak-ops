package io.yak.ops.common.enums;

/** Worker-to-Master quality report lifecycle marker. */
public enum DataQualityReportType {

    START,
    FINAL;

    public boolean matches(String value) {
        return name().equals(value);
    }
}
