package io.yak.ops.api.service;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.dao.entity.DataSyncRecoveryPoint;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowInstance;

/**
 * Executes lifecycle actions for offline and realtime data-sync instances.
 */
public interface DataSyncExecutorService {

    Integer execute(
            User user,
            TaskInstance instance,
            WorkflowInstance workflow,
            WorkflowDefinition publishedWorkflow,
            DataSyncRecoveryPoint recoveryPoint,
            DataSyncInstanceAction action,
            boolean savepointEnabled);
}
