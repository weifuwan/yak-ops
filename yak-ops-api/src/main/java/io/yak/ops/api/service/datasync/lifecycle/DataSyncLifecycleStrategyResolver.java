package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.common.enums.TaskExecuteType;


import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Resolves the lifecycle implementation from the persisted task execution type. */
@Component
@RequiredArgsConstructor
public class DataSyncLifecycleStrategyResolver {

    private final OfflineDataSyncLifecycleStrategy offline;
    private final RealtimeDataSyncLifecycleStrategy realtime;

    public DataSyncLifecycleStrategy resolve(TaskExecuteType executeType) {
        if (executeType == TaskExecuteType.BATCH) {
            return offline;
        }
        if (executeType == TaskExecuteType.STREAM) {
            return realtime;
        }
        throw new IllegalArgumentException("Unsupported DATA_SYNC execution type: " + executeType);
    }
}
