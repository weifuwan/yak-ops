package io.yak.ops.cdc.common.metrics;

import java.util.Map;

/**
 * Connector-facing bridge to the parent-loaded execution metrics registry.
 *
 * <p>Connector plugins may have isolated classloaders. Keep the shared state in yak-ops-common
 * and delegate here so source and sink plugins update the same per-execution counters.
 */
public final class DataSyncExecutionMetricsRegistry {

    private DataSyncExecutionMetricsRegistry() {
        throw new UnsupportedOperationException("Utility class");
    }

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

    public static void registerSource(String jobId) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.registerSource(jobId);
    }

    public static void registerSink(String jobId) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.registerSink(jobId);
    }

    public static void recordSourceMetric(
            String jobId,
            Map<String, String> taskVariables,
            String namespace,
            String schema,
            String table,
            String metricName,
            long delta) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.recordSourceMetric(
                jobId, taskVariables, namespace, schema, table, metricName, delta);
    }

    public static void recordSinkCommittedRows(
            String jobId,
            Map<String, String> taskVariables,
            String namespace,
            String schema,
            String table,
            long rows) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.recordSinkCommittedRows(
                jobId, taskVariables, namespace, schema, table, rows);
    }

    public static void registerTableMapping(String jobId, String sourceTable, String sinkTable) {
        io.yak.ops.common.metrics.DataSyncExecutionMetricsRegistry.registerTableMapping(
                jobId, sourceTable, sinkTable);
    }
}
