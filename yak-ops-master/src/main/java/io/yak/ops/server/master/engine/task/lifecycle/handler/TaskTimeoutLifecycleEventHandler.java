package io.yak.ops.server.master.engine.task.lifecycle.handler;

import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.entity.WorkflowInstance;
import io.yak.ops.plugin.task.api.enums.TaskTimeoutStrategy;
import io.yak.ops.server.master.engine.ILifecycleEventType;
import io.yak.ops.server.master.engine.graph.IWorkflowExecutionGraph;
import io.yak.ops.server.master.engine.task.execution.ITaskExecution;
import io.yak.ops.server.master.engine.task.lifecycle.TaskLifecycleEventType;
import io.yak.ops.server.master.engine.task.lifecycle.event.TaskKillLifecycleEvent;
import io.yak.ops.server.master.engine.task.lifecycle.event.TaskTimeoutLifecycleEvent;
import io.yak.ops.server.master.engine.task.statemachine.ITaskStateAction;
import io.yak.ops.server.master.engine.workflow.execution.IWorkflowExecution;
import io.yak.ops.service.alert.WorkflowAlertManager;
import io.yak.ops.service.dataquality.DataQualityExecutionReportService;

import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class TaskTimeoutLifecycleEventHandler extends AbstractTaskLifecycleEventHandler<TaskTimeoutLifecycleEvent> {

    private final WorkflowAlertManager workflowAlertManager;
    private final DataQualityExecutionReportService dataQualityExecutionReportService;

    public TaskTimeoutLifecycleEventHandler(final WorkflowAlertManager workflowAlertManager,
                                            final DataQualityExecutionReportService dataQualityExecutionReportService) {
        this.workflowAlertManager = workflowAlertManager;
        this.dataQualityExecutionReportService = dataQualityExecutionReportService;
    }

    @Override
    public void handle(final ITaskStateAction taskStateAction,
                       final IWorkflowExecution workflowExecution,
                       final ITaskExecution taskExecution,
                       final TaskTimeoutLifecycleEvent taskTimeoutLifecycleEvent) {
        final IWorkflowExecutionGraph workflowExecutionGraph = workflowExecution.getWorkflowExecutionGraph();
        if (!workflowExecutionGraph.isTaskExecutionActive(taskExecution)) {
            // The task instance is not active, means it is already finished.
            return;
        }
        final String taskName = taskExecution.getName();
        final TaskTimeoutStrategy timeoutNotifyStrategy = taskTimeoutLifecycleEvent.getTimeoutStrategy();
        if (timeoutNotifyStrategy == null) {
            log.info("The task {} TimeoutStrategy is null.", taskName);
            return;
        }

        final WorkflowInstance workflowInstance = workflowExecution.getWorkflowInstance();
        final boolean shouldSendAlert = workflowInstance.getWarningGroupId() != null;

        switch (timeoutNotifyStrategy) {
            case WARN:
                log.info("The task {} TimeoutStrategy is WARN, try to send a timeout alert.", taskName);
                if (shouldSendAlert) {
                    doTaskTimeoutAlert(taskExecution);
                } else {
                    log.info("Skipped sending timeout alert for task {} because warningGroupId is null.", taskName);
                }
                break;
            case FAILED:
                log.info("The task {} TimeoutStrategy is FAILED, try to publish a kill event.", taskName);
                reconcileDataQualityTimeout(taskExecution);
                doTaskTimeoutKill(taskExecution);
                break;
            case WARNFAILED:
                log.info(
                        "The task {} TimeoutStrategy is WARNFAILED, try to publish a kill event and send a timeout alert.",
                        taskName);
                reconcileDataQualityTimeout(taskExecution);
                doTaskTimeoutKill(taskExecution);
                if (shouldSendAlert) {
                    doTaskTimeoutAlert(taskExecution);
                } else {
                    log.info("Skipped sending timeout alert for task {} because warningGroupId is null.", taskName);
                }
                break;
            default:
                log.warn("The task {} TimeoutStrategy is invalided.", taskName);
                break;
        }
    }

    private void reconcileDataQualityTimeout(final ITaskExecution taskExecution) {
        if ("DATA_QUALITY".equals(taskExecution.getTaskInstance().getTaskType())) {
            dataQualityExecutionReportService.finalizeUnreported(
                    taskExecution.getId(), "DATA_QUALITY task timed out before reporting final results");
        }
    }

    private void doTaskTimeoutKill(final ITaskExecution taskExecution) {
        taskExecution.getWorkflowEventBus().publish(TaskKillLifecycleEvent.of(taskExecution));
    }

    private void doTaskTimeoutAlert(final ITaskExecution taskExecution) {
        final WorkflowInstance workflowInstance = taskExecution.getWorkflowInstance();
        final TaskInstance taskInstance = taskExecution.getTaskInstance();
        workflowAlertManager.sendTaskTimeoutAlert(workflowInstance, taskInstance);
    }

    @Override
    public ILifecycleEventType matchEventType() {
        return TaskLifecycleEventType.TIMEOUT;
    }
}
