package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowInstance;

import lombok.Builder;
import lombok.Value;

/** Immutable execution context shared by the DATA_SYNC lifecycle strategies. */
@Value
@Builder
public class DataSyncLifecycleContext {

    private User user;
    private long projectCode;
    private TaskInstance taskInstance;
    private WorkflowInstance workflowInstance;
    private DataSyncRecoveryPoint recoveryPoint;
    private boolean savepointEnabled;
}
