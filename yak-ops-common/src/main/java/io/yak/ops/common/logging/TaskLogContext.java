package io.yak.ops.common.logging;

import org.slf4j.MDC;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;

/** Thread-scoped logging context shared by task execution and embedded runtimes. */
public final class TaskLogContext {

    public static final String WORKFLOW_INSTANCE_ID = "workflowInstanceId";
    public static final String TASK_INSTANCE_ID = "taskInstanceId";
    public static final String TASK_INSTANCE_LOG_FULL_PATH = "taskInstanceLogFullPath";
    public static final String FLINK_JOB_ID = "flink-job-id";

    private TaskLogContext() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static Scope openTask(Integer workflowInstanceId, int taskInstanceId, String logPath) {
        Map<String, String> context = capture();
        context.remove(WORKFLOW_INSTANCE_ID);
        context.remove(TASK_INSTANCE_ID);
        context.remove(TASK_INSTANCE_LOG_FULL_PATH);
        context.remove(FLINK_JOB_ID);

        if (workflowInstanceId != null) {
            context.put(WORKFLOW_INSTANCE_ID, String.valueOf(workflowInstanceId));
        }
        context.put(TASK_INSTANCE_ID, String.valueOf(taskInstanceId));
        if (isNotBlank(logPath)) {
            context.put(TASK_INSTANCE_LOG_FULL_PATH, logPath);
        }
        return open(context);
    }

    public static Scope openWithJobId(String jobId) {
        Map<String, String> context = capture();
        if (isNotBlank(jobId)) {
            context.put(FLINK_JOB_ID, jobId);
        } else {
            context.remove(FLINK_JOB_ID);
        }
        return open(context);
    }

    public static Map<String, String> jobContext(String jobId) {
        if (!isNotBlank(jobId)) {
            return Collections.emptyMap();
        }
        Map<String, String> context = new HashMap<>();
        context.put(FLINK_JOB_ID, jobId);
        return Collections.unmodifiableMap(context);
    }

    public static Map<String, String> capture() {
        Map<String, String> context = MDC.getCopyOfContextMap();
        return context == null ? new HashMap<>() : new HashMap<>(context);
    }

    /** Replaces the current thread context and restores its previous value when closed. */
    public static Scope open(Map<String, String> context) {
        Map<String, String> previous = MDC.getCopyOfContextMap();
        if (context == null || context.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(new HashMap<>(context));
        }
        return () -> restore(previous);
    }

    public static Runnable wrap(Runnable task) {
        return wrap(task, capture());
    }

    /** Captures the supplied context for the complete lifetime of the submitted task. */
    public static Runnable wrap(Runnable task, Map<String, String> context) {
        Objects.requireNonNull(task, "task");
        Map<String, String> snapshot = context == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(context));
        return () -> {
            try (Scope ignored = open(snapshot)) {
                task.run();
            }
        };
    }

    public static <T> Callable<T> wrap(Callable<T> task, Map<String, String> context) {
        Objects.requireNonNull(task, "task");
        Map<String, String> snapshot = context == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(context));
        return () -> {
            try (Scope ignored = open(snapshot)) {
                return task.call();
            }
        };
    }

    public static String currentTaskLogPath() {
        return MDC.get(TASK_INSTANCE_LOG_FULL_PATH);
    }

    private static void restore(Map<String, String> previous) {
        if (previous == null || previous.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(previous);
        }
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
