package io.yak.ops.common.enums;

public enum DataSyncMetricsState {

    AVAILABLE,
    UNAVAILABLE,
    PARTIAL,
    STALE;

    public boolean matches(String value) {
        return name().equals(value);
    }
}
