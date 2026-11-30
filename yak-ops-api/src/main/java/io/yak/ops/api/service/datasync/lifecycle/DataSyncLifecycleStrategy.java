package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.common.enums.TaskExecuteType;

/** Runtime-specific lifecycle operations for a DATA_SYNC task instance. */
public interface DataSyncLifecycleStrategy {

    boolean supports(TaskExecuteType executeType);

    Integer execute(DataSyncLifecycleContext context, DataSyncInstanceAction action);
}
