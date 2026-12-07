package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.api.enums.DataSyncInstanceAction;
import io.yak.ops.api.enums.ExecuteType;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.dao.entity.WorkflowInstance;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Workflow-native lifecycle operations for bounded DATA_SYNC executions. */
@Component
@RequiredArgsConstructor
public class OfflineDataSyncLifecycleStrategy implements DataSyncLifecycleStrategy {

    private final ExecutorService executorService;



    private static void requireWorkflowInstance(WorkflowInstance workflow, int instanceId) {
        if (workflow == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                    "实例缺少关联工作流：" + instanceId);
        }
    }

    @Override
    public Integer execute(DataSyncLifecycleContext context, DataSyncInstanceAction action) {
        WorkflowInstance workflow = context.getWorkflowInstance();
        int instanceId = context.getTaskInstance().getId();
        requireWorkflowInstance(workflow, instanceId);

        switch (action) {
            case STOP:
                executorService.controlWorkflowInstance(
                        context.getUser(), workflow.getId(), ExecuteType.STOP);
                return null;
            case RESUME:
                executorService.controlWorkflowInstance(
                        context.getUser(), workflow.getId(), ExecuteType.RECOVER_SUSPENDED_PROCESS);
                return null;
            case RECOVER_FAILURE:
                executorService.controlWorkflowInstance(
                        context.getUser(), workflow.getId(), ExecuteType.START_FAILURE_TASK_PROCESS);
                return null;
            case RERUN:
                executorService.controlWorkflowInstance(
                        context.getUser(), workflow.getId(), ExecuteType.REPEAT_RUNNING);
                return null;
            default:
                throw new ServiceException(
                        Status.REQUEST_PARAMS_NOT_VALID_ERROR, "action");
        }
    }
}
