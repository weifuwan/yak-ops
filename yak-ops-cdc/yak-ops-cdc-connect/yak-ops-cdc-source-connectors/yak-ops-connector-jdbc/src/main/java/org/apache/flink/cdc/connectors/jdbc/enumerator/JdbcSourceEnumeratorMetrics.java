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
        if (splits == null) {
            return;
        }
        for (JdbcSourceSplit split : splits) {
            if (split == null || !registeredSplitIds.add(split.splitId())) {
                continue;
            }
            TableMetrics metrics = tableMetrics(split.getTableId());
            metrics.registerSplit();
            metricsBySplitId.put(split.splitId(), metrics);
            remaining.incrementAndGet();
        }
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

    public void markFinished(String splitId) {
        if (splitId == null || !finishedSplitIds.add(splitId)) {
            return;
        }
        finished.incrementAndGet();
        TableMetrics metrics = metricsBySplitId.get(splitId);
        if (metrics != null) {
            metrics.markFinished();
        }
    }

    private TableMetrics tableMetrics(TableId tableId) {
        String catalog = tableId == null ? "" : value(tableId.catalog());
        String schema = tableId == null ? "" : value(tableId.schema());
        String table = tableId == null ? "" : value(tableId.table());
        String key = catalog + "." + schema + "." + table;
        return tableMetrics.computeIfAbsent(key, ignored -> new TableMetrics(
                new MetricGroupPath(catalog, schema, table)));
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }

    private final class TableMetrics {

        private final AtomicLong processed = new AtomicLong();
        private final AtomicLong remaining = new AtomicLong();
        private final AtomicLong finished = new AtomicLong();

        private TableMetrics(MetricGroupPath path) {
            MetricGroup group = path.create();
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

        private void markFinished() {
            finished.incrementAndGet();
        }
    }

    private final class MetricGroupPath {

        private final String catalog;
        private final String schema;
        private final String table;

        private MetricGroupPath(String catalog, String schema, String table) {
            this.catalog = catalog;
            this.schema = schema;
            this.table = table;
        }

        private MetricGroup create() {
            return rootMetricGroup
                    .addGroup("namespace", catalog)
                    .addGroup("schema", schema)
                    .addGroup("table", table);
        }
    }

    private MetricGroup rootMetricGroup;
}
