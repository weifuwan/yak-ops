package io.yak.ops.common.enums;

public enum DataSyncRecoveryState {

    CREATING,
    AVAILABLE,
    FAILED,
    USED,
    SUPERSEDED,
    EXPIRED;

    public boolean matches(String value) {
        return name().equals(value);
    }

    public static DataSyncRecoveryState fromStored(String value) {
        for (DataSyncRecoveryState state : values()) {
            if (state.matches(value)) {
                return state;
            }
        }
        return null;
    }
}
