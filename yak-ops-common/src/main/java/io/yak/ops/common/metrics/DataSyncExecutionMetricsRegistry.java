package io.yak.ops.common.metrics;

import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import lombok.experimental.UtilityClass;

/** Keeps batch counters available after Flink removes completed task metrics from its REST cache. */
@UtilityClass
public class DataSyncExecutionMetricsRegistry {

    private static final ConcurrentMap<String, DataSyncExecutionMetrics> EXECUTIONS =
            new ConcurrentHashMap<>();

    public static void start(String jobId) {
        if (StringUtils.isNotBlank(jobId)) {
            EXECUTIONS.put(jobId, new DataSyncExecutionMetrics(jobId));
        }
    }

    public static boolean isRegistered(String jobId) {
        return StringUtils.isNotBlank(jobId) && EXECUTIONS.containsKey(jobId);
    }

    public static void remove(String jobId) {
        if (StringUtils.isNotBlank(jobId)) {
            EXECUTIONS.remove(jobId);
        }
    }

    public static Map<String, Long> snapshot(String jobId) {
        DataSyncExecutionMetrics metrics =
                StringUtils.isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        return metrics == null ? Collections.emptyMap() : metrics.snapshot();
    }

    public static DataSyncTaskMetrics registerSource(
            String jobId, Map<String, String> taskVariables) {
        DataSyncExecutionMetrics metrics =
                StringUtils.isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        if (metrics == null) {
            return DataSyncTaskMetrics.noop();
        }
        metrics.registerSource();
        return metrics.registerTask(taskVariables);
    }

    public static DataSyncTaskMetrics registerSink(
            String jobId, Map<String, String> taskVariables) {
        DataSyncExecutionMetrics metrics =
                StringUtils.isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        if (metrics == null) {
            return DataSyncTaskMetrics.noop();
        }
        metrics.registerSink();
        return metrics.registerTask(taskVariables);
    }

    public static void registerTableMapping(String jobId, String sourceTable, String sinkTable) {
        DataSyncExecutionMetrics metrics =
                StringUtils.isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        if (metrics != null) {
            metrics.registerTableMapping(sourceTable, sinkTable);
        }
    }
}
