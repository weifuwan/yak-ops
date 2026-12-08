package org.apache.flink.cdc.connectors.jdbc.enumerator;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;
import org.apache.flink.metrics.MetricGroup;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Coordinator-side JDBC snapshot split gauges consumed by the DataSync Flink REST collector. */
public final class JdbcSourceEnumeratorMetrics {

    private final MetricGroup rootMetricGroup;
    private final AtomicLong processed = new AtomicLong();
    private final AtomicLong remaining = new AtomicLong();
    private final AtomicLong finished = new AtomicLong();
    private final Set<String> registeredSplitIds = ConcurrentHashMap.newKeySet();
    private final Set<String> assignedSplitIds = ConcurrentHashMap.newKeySet();
    private final Set<String> finishedSplitIds = ConcurrentHashMap.newKeySet();
    private final Map<String, TableMetrics> tableMetrics = new ConcurrentHashMap<>();
    private final Map<String, TableMetrics> metricsBySplitId = new ConcurrentHashMap<>();

    public JdbcSourceEnumeratorMetrics(MetricGroup metricGroup) {
        this.rootMetricGroup = metricGroup;
        metricGroup.gauge("numSnapshotSplitsProcessed", processed::get);
        metricGroup.gauge("numSnapshotSplitsRemaining", remaining::get);
        metricGroup.gauge("numSnapshotSplitsFinished", finished::get);
    }

    public void registerSplits(List<JdbcSourceSplit> splits) {
        if (splits != null) {
            splits.forEach(
                    split -> {
                        if (split != null) {
                            registerSplit(split.splitId(), split.getTableId());
                        }
                    });
        }
    }

    private TableMetrics registerSplit(String splitId, TableId tableId) {
        if (splitId == null) {
            return null;
        }
        if (!registeredSplitIds.add(splitId)) {
            return metricsBySplitId.get(splitId);
        }
        TableMetrics metrics = tableMetrics(tableId);
        metrics.registerSplit();
        metricsBySplitId.put(splitId, metrics);
        remaining.incrementAndGet();
        return metrics;
    }

    public void markAssigned(JdbcSourceSplit split) {
        if (split == null || !assignedSplitIds.add(split.splitId())) {
            return;
        }
        processed.incrementAndGet();
        remaining.updateAndGet(value -> Math.max(0L, value - 1L));
        TableMetrics metrics = metricsBySplitId.get(split.splitId());
        if (metrics != null) {
            metrics.markAssigned();
        }
    }

    public void markReturned(JdbcSourceSplit split) {
        if (split == null || !assignedSplitIds.remove(split.splitId())
                || finishedSplitIds.contains(split.splitId())) {
            return;
        }
        processed.updateAndGet(value -> Math.max(0L, value - 1L));
        remaining.incrementAndGet();
        TableMetrics metrics = metricsBySplitId.get(split.splitId());
        if (metrics != null) {
            metrics.markReturned();
        }
    }

    public void markFinished(String splitId) {
        markFinished(splitId, null);
    }

    public void markFinished(String splitId, TableId tableId) {
        if (splitId == null || !finishedSplitIds.add(splitId)) {
            return;
        }
        finished.incrementAndGet();
        TableMetrics metrics = metricsBySplitId.get(splitId);
        if (metrics == null && tableId != null) {
            metrics = registerSplit(splitId, tableId);
        }
        if (metrics != null) {
            if (assignedSplitIds.add(splitId)) {
                processed.incrementAndGet();
                remaining.updateAndGet(value -> Math.max(0L, value - 1L));
                metrics.markAssigned();
            }
            metrics.markFinished();
        }
    }

    private TableMetrics tableMetrics(TableId tableId) {
        String namespace = tableId == null ? "" : value(tableId.getNamespace());
        String schema = tableId == null ? "" : value(tableId.getSchemaName());
        String table = tableId == null ? "" : value(tableId.getTableName());
        String key = namespace + "." + schema + "." + table;
        return tableMetrics.computeIfAbsent(key, ignored -> new TableMetrics(
                rootMetricGroup
                        .addGroup("namespace", namespace)
                        .addGroup("schema", schema)
                        .addGroup("table", table)));
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }

    private final class TableMetrics {

        private final AtomicLong processed = new AtomicLong();
        private final AtomicLong remaining = new AtomicLong();
        private final AtomicLong finished = new AtomicLong();

        private TableMetrics(MetricGroup group) {
            group.gauge("numSnapshotSplitsProcessed", processed::get);
            group.gauge("numSnapshotSplitsRemaining", remaining::get);
            group.gauge("numSnapshotSplitsFinished", finished::get);
        }

        private void registerSplit() {
            remaining.incrementAndGet();
        }

        private void markAssigned() {
            processed.incrementAndGet();
            remaining.updateAndGet(value -> Math.max(0L, value - 1L));
        }

        private void markReturned() {
            processed.updateAndGet(value -> Math.max(0L, value - 1L));
            remaining.incrementAndGet();
        }

        private void markFinished() {
            finished.incrementAndGet();
        }
    }

}
