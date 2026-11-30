package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.dao.repository.WorkflowInstanceDao;

/** Shared guards for runtime-specific DATA_SYNC lifecycle strategies. */
public abstract class AbstractDataSyncLifecycleStrategy implements DataSyncLifecycleStrategy {

    protected static void requireWorkflowInstance(WorkflowInstance workflow, int instanceId) {
        if (workflow == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                    "实例缺少关联工作流：" + instanceId);
        }
    }

    protected static void ensureNoActiveWorkflow(
            WorkflowInstance sourceWorkflow, WorkflowInstanceDao workflowInstanceDao) {
        if (workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                sourceWorkflow.getWorkflowDefinitionCode(),
                WorkflowExecutionStatus.NOT_TERMINAL_STATES).size() > 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "该数据同步任务已有运行中的实例，请先停止当前实例");
        }
    }
}
