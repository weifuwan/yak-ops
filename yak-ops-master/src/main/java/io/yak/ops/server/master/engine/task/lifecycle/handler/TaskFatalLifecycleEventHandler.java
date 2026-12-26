package io.yak.ops.server.master.engine.task.lifecycle.handler;

import io.yak.ops.server.master.engine.ILifecycleEventType;
import io.yak.ops.server.master.engine.task.execution.ITaskExecution;
import io.yak.ops.server.master.engine.task.lifecycle.TaskLifecycleEventType;
import io.yak.ops.server.master.engine.task.lifecycle.event.TaskFatalLifecycleEvent;
import io.yak.ops.server.master.engine.task.statemachine.ITaskStateAction;
import io.yak.ops.server.master.engine.workflow.execution.IWorkflowExecution;
import io.yak.ops.service.dataquality.DataQualityExecutionReportService;

import org.springframework.stereotype.Component;

@Component
public class TaskFatalLifecycleEventHandler extends AbstractTaskLifecycleEventHandler<TaskFatalLifecycleEvent> {

    private final DataQualityExecutionReportService dataQualityExecutionReportService;

    public TaskFatalLifecycleEventHandler(final DataQualityExecutionReportService dataQualityExecutionReportService) {
        this.dataQualityExecutionReportService = dataQualityExecutionReportService;
    }

    @Override
    public void handle(final ITaskStateAction taskStateAction,
                       final IWorkflowExecution workflowExecution,
                       final ITaskExecution taskExecution,
                       final TaskFatalLifecycleEvent taskFatalEvent) {
        taskStateAction.onFatalEvent(workflowExecution, taskExecution, taskFatalEvent);
        if ("DATA_QUALITY".equals(taskExecution.getTaskInstance().getTaskType())) {
            dataQualityExecutionReportService.finalizeUnreported(
                    taskExecution.getId(), "DATA_QUALITY task failed fatally before reporting final results");
        }
    }

    @Override
    public ILifecycleEventType matchEventType() {
        return TaskLifecycleEventType.FATAL;
    }
}
