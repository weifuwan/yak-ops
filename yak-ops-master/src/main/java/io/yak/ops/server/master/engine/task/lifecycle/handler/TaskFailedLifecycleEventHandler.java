package io.yak.ops.server.master.engine.task.lifecycle.handler;

import io.yak.ops.server.master.engine.ILifecycleEventType;
import io.yak.ops.server.master.engine.task.client.TaskExecutorClient;
import io.yak.ops.server.master.engine.task.execution.ITaskExecution;
import io.yak.ops.server.master.engine.task.lifecycle.TaskLifecycleEventType;
import io.yak.ops.server.master.engine.task.lifecycle.event.TaskFailedLifecycleEvent;
import io.yak.ops.server.master.engine.task.statemachine.ITaskStateAction;
import io.yak.ops.server.master.engine.workflow.execution.IWorkflowExecution;
import io.yak.ops.service.dataquality.DataQualityExecutionReportService;
import io.yak.ops.task.executor.eventbus.ITaskExecutorLifecycleEventReporter;
import io.yak.ops.task.executor.events.TaskExecutorLifecycleEventType;

import org.springframework.stereotype.Component;

@Component
public class TaskFailedLifecycleEventHandler extends AbstractTaskLifecycleEventHandler<TaskFailedLifecycleEvent> {

    private final TaskExecutorClient taskExecutorClient;
    private final DataQualityExecutionReportService dataQualityExecutionReportService;

    public TaskFailedLifecycleEventHandler(final TaskExecutorClient taskExecutorClient,
                                           final DataQualityExecutionReportService dataQualityExecutionReportService) {
        this.taskExecutorClient = taskExecutorClient;
        this.dataQualityExecutionReportService = dataQualityExecutionReportService;
    }

    @Override
    public void handle(final ITaskStateAction taskStateAction,
                       final IWorkflowExecution workflowExecution,
                       final ITaskExecution taskExecution,
                       final TaskFailedLifecycleEvent event) {
        taskStateAction.onFailedEvent(workflowExecution, taskExecution, event);
        reconcileDataQualityExecution(taskExecution);
        taskExecutorClient.ackTaskExecutorLifecycleEvent(
                taskExecution,
                new ITaskExecutorLifecycleEventReporter.TaskExecutorLifecycleEventAck(
                        taskExecution.getId(),
                        TaskExecutorLifecycleEventType.FAILED));
    }

    private void reconcileDataQualityExecution(final ITaskExecution taskExecution) {
        if (!"DATA_QUALITY".equals(taskExecution.getTaskInstance().getTaskType())) {
            return;
        }
        dataQualityExecutionReportService.finalizeUnreported(
                taskExecution.getId(), "DATA_QUALITY task failed before reporting final results");
    }

    @Override
    public ILifecycleEventType matchEventType() {
        return TaskLifecycleEventType.FAILED;
    }
}
