package io.yak.ops.common.metrics;

import org.apache.commons.lang3.StringUtils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.LongAdder;

/** Counters owned by one Flink task attempt. */
public final class DataSyncTaskMetrics {

    private static final DataSyncTaskMetrics NOOP = new DataSyncTaskMetrics(-1, false);

    private final int attemptNumber;
    private final boolean enabled;
    private final ConcurrentMap<String, LongAdder> counters = new ConcurrentHashMap<>();

    DataSyncTaskMetrics(int attemptNumber) {
        this(attemptNumber, true);
    }

    private DataSyncTaskMetrics(int attemptNumber, boolean enabled) {
        this.attemptNumber = attemptNumber;
        this.enabled = enabled;
    }

    static DataSyncTaskMetrics noop() {
        return NOOP;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Resolve once during operator initialization and update the returned counter in the hot path. */
    public LongAdder counter(String metricName) {
        return enabled && StringUtils.isNotBlank(metricName)
                ? getCounter(executionMetricId(metricName))
                : new LongAdder();
    }

    /** Resolve once per table and retain the returned counter for that table's lifetime. */
    public LongAdder tableCounter(
            String metricName, String namespace, String schema, String table) {
        return enabled && StringUtils.isNotBlank(metricName) && StringUtils.isNotBlank(table)
                ? getCounter(tableMetricId(namespace, schema, table, metricName))
                : new LongAdder();
    }

    void mergeInto(Map<String, Long> snapshot) {
        if (enabled) {
            counters.forEach((metricId, counter) ->
                    snapshot.merge(metricId, counter.sum(), Long::sum));
        }
    }

    static String executionMetricId(String metricName) {
        return "yakOps.execution." + metricName;
    }

    static String tableMetricId(
            String namespace, String schema, String table, String metricName) {
        return "yakOps.namespace." + StringUtils.defaultString(namespace)
                + ".schema." + StringUtils.defaultString(schema)
                + ".table." + StringUtils.defaultString(table)
                + "." + metricName;
    }

    private LongAdder getCounter(String metricId) {
        return counters.computeIfAbsent(metricId, ignored -> new LongAdder());
    }
}
