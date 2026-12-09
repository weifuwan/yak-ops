package io.yak.ops.cdc.common.metrics;

import io.yak.ops.common.metrics.DataSyncTaskMetrics;

import java.util.Map;

import lombok.experimental.UtilityClass;

/** Connector-facing bridge to the parent-loaded execution metrics registry. */
@UtilityClass
public class DataSyncExecutionMetricsRegistry {

    public static void start(String jobId) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.start(jobId);
    }

    public static boolean isRegistered(String jobId) {
        return io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.isRegistered(jobId);
    }

    public static void remove(String jobId) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.remove(jobId);
    }

    public static Map<String, Long> snapshot(String jobId) {
        return io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.snapshot(jobId);
    }

    public static DataSyncTaskMetrics registerSource(
            String jobId, Map<String, String> taskVariables) {
        return io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.registerSource(
                jobId, taskVariables);
    }

    public static DataSyncTaskMetrics registerSink(
            String jobId, Map<String, String> taskVariables) {
        return io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.registerSink(
                jobId, taskVariables);
    }

    public static void registerTableMapping(String jobId, String sourceTable, String sinkTable) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.registerTableMapping(
                jobId, sourceTable, sinkTable);
    }
}
