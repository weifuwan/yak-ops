package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.api.enums.DataSyncInstanceAction;

/** Runtime-specific lifecycle operations for a DATA_SYNC task instance. */
public interface DataSyncLifecycleStrategy {

    Integer execute(DataSyncLifecycleContext context, DataSyncInstanceAction action);
}
