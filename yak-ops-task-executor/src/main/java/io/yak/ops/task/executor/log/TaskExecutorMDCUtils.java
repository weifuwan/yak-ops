package io.yak.ops.task.executor.log;

import io.yak.ops.common.logging.TaskLogContext;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.task.executor.ITaskExecutor;

public final class TaskExecutorMDCUtils {

    private TaskExecutorMDCUtils() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static MDCAutoClosable logWithMDC(final ITaskExecutor taskExecutor) {
        TaskExecutionContext context = taskExecutor.getTaskExecutionContext();
        return logWithMDC(context.getWorkflowInstanceId(), taskExecutor.getId(), context.getLogPath());
    }

    public static MDCAutoClosable logWithMDC(final int taskInstanceId) {
        return logWithMDC(null, taskInstanceId, null);
    }

    public static MDCAutoClosable logWithMDC(final int taskInstanceId, final String logPath) {
        return logWithMDC(null, taskInstanceId, logPath);
    }

    private static MDCAutoClosable logWithMDC(
            Integer workflowInstanceId, int taskInstanceId, String logPath) {
        TaskLogContext.Scope scope =
                TaskLogContext.openTask(workflowInstanceId, taskInstanceId, logPath);
        return scope::close;
    }

    public interface MDCAutoClosable extends AutoCloseable {
        @Override
        void close();
    }
}
