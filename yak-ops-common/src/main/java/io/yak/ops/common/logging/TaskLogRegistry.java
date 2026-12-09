package io.yak.ops.common.logging;

import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Associates Flink job identities and user-code classloaders with their owning task log.
 *
 * <p>Classloader mappings are deliberately fail-closed: if a classloader is shared by concurrent
 * jobs, it cannot be used to choose a task log until only one owner remains.
 */
public final class TaskLogRegistry {

    private static final ConcurrentMap<String, String> JOB_LOG_PATHS = new ConcurrentHashMap<>();
    private static final Map<ClassLoader, Set<String>> CLASS_LOADER_JOB_IDS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private TaskLogRegistry() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static void registerJob(String jobId, String taskLogPath) {
        if (isNotBlank(jobId) && isNotBlank(taskLogPath)) {
            JOB_LOG_PATHS.put(jobId, taskLogPath);
        }
    }

    public static void registerClassLoader(ClassLoader classLoader, String jobId) {
        if (classLoader == null || !isNotBlank(jobId)) {
            return;
        }
        synchronized (CLASS_LOADER_JOB_IDS) {
            CLASS_LOADER_JOB_IDS.computeIfAbsent(classLoader, ignored -> new HashSet<>()).add(jobId);
        }
    }

    public static void unregisterJob(String jobId) {
        if (!isNotBlank(jobId)) {
            return;
        }
        JOB_LOG_PATHS.remove(jobId);
        synchronized (CLASS_LOADER_JOB_IDS) {
            Iterator<Map.Entry<ClassLoader, Set<String>>> iterator =
                    CLASS_LOADER_JOB_IDS.entrySet().iterator();
            while (iterator.hasNext()) {
                Set<String> jobIds = iterator.next().getValue();
                jobIds.remove(jobId);
                if (jobIds.isEmpty()) {
                    iterator.remove();
                }
            }
        }
    }

    public static String jobIdFromMetricVariables(Map<String, String> variables) {
        if (variables == null) {
            return null;
        }
        String jobId = variables.get("<job_id>");
        if (!isNotBlank(jobId)) {
            jobId = variables.get(TaskLogContext.FLINK_JOB_ID);
        }
        if (!isNotBlank(jobId)) {
            jobId = variables.get("job_id");
        }
        return isNotBlank(jobId) ? jobId : null;
    }

    /**
     * Resolves a log path from the event's captured MDC first, then from the event thread's
     * classloader. The classloader fallback is needed for connector-owned threads that do not
     * propagate Flink's job MDC.
     */
    public static String resolveTaskLogPath(Map<String, String> eventMdc, ClassLoader classLoader) {
        if (eventMdc != null) {
            String directPath = eventMdc.get(TaskLogContext.TASK_INSTANCE_LOG_FULL_PATH);
            if (isNotBlank(directPath)) {
                return directPath;
            }

            String jobId = eventMdc.get(TaskLogContext.FLINK_JOB_ID);
            if (isNotBlank(jobId)) {
                return JOB_LOG_PATHS.get(jobId);
            }
        }

        String classLoaderJobId = resolveClassLoaderJobId(classLoader);
        return classLoaderJobId == null ? null : JOB_LOG_PATHS.get(classLoaderJobId);
    }

    private static String resolveClassLoaderJobId(ClassLoader classLoader) {
        if (classLoader == null) {
            return null;
        }
        synchronized (CLASS_LOADER_JOB_IDS) {
            Set<String> jobIds = CLASS_LOADER_JOB_IDS.get(classLoader);
            if (jobIds == null || jobIds.size() != 1) {
                return null;
            }
            return jobIds.iterator().next();
        }
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
