package io.yak.ops.common.enums;

public enum DataSyncReportType {

    SNAPSHOT,
    FINAL;

    public boolean matches(String value) {
        return name().equals(value);
    }
}
