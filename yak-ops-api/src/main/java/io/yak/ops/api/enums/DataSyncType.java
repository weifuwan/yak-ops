package io.yak.ops.api.enums;

import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;

public enum DataSyncType {

    OFFLINE(ExecutionMode.BATCH),
    REALTIME(ExecutionMode.STREAMING);

    private final ExecutionMode mode;

    DataSyncType(ExecutionMode mode) {
        this.mode = mode;
    }

    public static DataSyncType fromExecution(ExecutionMode mode) {
        for (DataSyncType type : values()) {
            if (type.mode == mode) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unsupported execution mode: " + mode);
    }

    public static String label(int code) {
        for (DataSyncType type : values()) {
            if (type.toTaskExecuteType().getCode() == code) {
                return type.name();
            }
        }
        return "UNKNOWN";
    }

    public TaskExecuteType toTaskExecuteType() {
        return mode.taskType();
    }
}
