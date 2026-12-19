package io.yak.ops.common.enums;

public enum DataSyncRecoveryType {

    CHECKPOINT,
    SAVEPOINT;

    public boolean matches(String value) {
        return name().equals(value);
    }
}
