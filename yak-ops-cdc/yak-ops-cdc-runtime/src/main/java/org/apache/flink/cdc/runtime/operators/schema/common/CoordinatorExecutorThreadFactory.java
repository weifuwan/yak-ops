package org.apache.flink.cdc.runtime.operators.schema.common;

import io.yak.ops.common.logging.TaskLogContext;

import org.apache.flink.util.FatalExitExceptionHandler;

import java.util.concurrent.ThreadFactory;

/** Creates coordinator threads with the owning Flink job's logging context. */
public class CoordinatorExecutorThreadFactory implements ThreadFactory {

    private final String coordinatorThreadName;
    private final ClassLoader cl;
    private final Thread.UncaughtExceptionHandler errorHandler;
    private final String jobId;

    private Thread t;

    public CoordinatorExecutorThreadFactory(
            final String coordinatorThreadName, final ClassLoader contextClassLoader) {
        this(coordinatorThreadName, contextClassLoader, FatalExitExceptionHandler.INSTANCE, null);
    }

    public CoordinatorExecutorThreadFactory(
            final String coordinatorThreadName,
            final ClassLoader contextClassLoader,
            final Thread.UncaughtExceptionHandler errorHandler) {
        this(coordinatorThreadName, contextClassLoader, errorHandler, null);
    }

    public CoordinatorExecutorThreadFactory(
            final String coordinatorThreadName,
            final ClassLoader contextClassLoader,
            final String jobId) {
        this(coordinatorThreadName, contextClassLoader, FatalExitExceptionHandler.INSTANCE, jobId);
    }

    private CoordinatorExecutorThreadFactory(
            final String coordinatorThreadName,
            final ClassLoader contextClassLoader,
            final Thread.UncaughtExceptionHandler errorHandler,
            final String jobId) {
        this.coordinatorThreadName = coordinatorThreadName;
        this.cl = contextClassLoader;
        this.errorHandler = errorHandler;
        this.jobId = jobId;
    }

    @Override
    public synchronized Thread newThread(Runnable runnable) {
        if (t != null) {
            throw new Error(
                    "This indicates that a fatal error has happened and caused the "
                            + "coordinator executor thread to exit. Check the earlier logs"
                            + "to see the root cause of the problem.");
        }
        Runnable task = jobId == null
                ? runnable
                : TaskLogContext.wrap(runnable, TaskLogContext.jobContext(jobId));
        t = new Thread(task, coordinatorThreadName);
        t.setContextClassLoader(cl);
        t.setUncaughtExceptionHandler(errorHandler);
        return t;
    }
}
