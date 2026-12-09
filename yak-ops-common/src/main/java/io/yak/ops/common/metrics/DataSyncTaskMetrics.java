package io.yak.ops.common.metrics;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.LongAdder;

import org.apache.commons.lang3.StringUtils;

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

    public void increment(String metricName, long delta) {
        if (!enabled || delta <= 0L || StringUtils.isBlank(metricName)) {
            return;
        }
        add(executionMetricId(metricName), delta);
    }

    public void increment(
            String metricName,
            String namespace,
            String schema,
            String table,
            long delta) {
        if (!enabled || delta <= 0L || StringUtils.isBlank(metricName)) {
            return;
        }
        add(executionMetricId(metricName), delta);
        if (StringUtils.isNotBlank(table)) {
            add(tableMetricId(namespace, schema, table, metricName), delta);
        }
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

    private void add(String metricId, long delta) {
        counters.computeIfAbsent(metricId, ignored -> new LongAdder()).add(delta);
    }
}
