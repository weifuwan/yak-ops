package org.apache.flink.cdc.connectors.base.source.metrics;

import org.apache.flink.metrics.Gauge;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.metrics.groups.SplitEnumeratorMetricGroup;

import io.debezium.relational.TableId;
import org.apache.commons.lang3.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Shared implementation of source-enumerator phase and snapshot-split metrics. */
public abstract class AbstractSourceEnumeratorMetrics implements SourceEnumeratorMetrics {

    private final SplitEnumeratorMetricGroup metricGroup;
    private final AtomicInteger numTablesRemaining = new AtomicInteger();
    private volatile int isSnapshotting = UNDEFINED;
    private volatile int isStreamReading = UNDEFINED;

    private final Map<TableId, SourceEnumeratorMetrics.TableMetrics> tableMetricsMap =
            new ConcurrentHashMap<>();

    protected AbstractSourceEnumeratorMetrics(SplitEnumeratorMetricGroup metricGroup) {
        this.metricGroup = metricGroup;
        metricGroup.gauge(IS_SNAPSHOTTING, () -> isSnapshotting);
        metricGroup.gauge(IS_STREAM_READING, () -> isStreamReading);
        metricGroup.gauge(NUM_TABLES_REMAINING, numTablesRemaining::get);
    }

    @Override
    public void enterSnapshotPhase() {
        isSnapshotting = 1;
    }

    @Override
    public void exitSnapshotPhase() {
        isSnapshotting = 0;
    }

    @Override
    public void enterStreamReading() {
        isStreamReading = 1;
    }

    @Override
    public void exitStreamReading() {
        isStreamReading = 0;
    }

    @Override
    public void registerMetrics(
            Gauge<Integer> numTablesSnapshotted,
            Gauge<Integer> numSnapshotSplitsProcessed,
            Gauge<Integer> numSnapshotSplitsRemaining) {
        metricGroup.gauge(NUM_TABLES_SNAPSHOTTED, numTablesSnapshotted);
        metricGroup.gauge(NUM_SNAPSHOT_SPLITS_PROCESSED, numSnapshotSplitsProcessed);
        metricGroup.gauge(NUM_SNAPSHOT_SPLITS_REMAINING, numSnapshotSplitsRemaining);
    }

    @Override
    public void addNewTables(int numNewTables) {
        if (numNewTables > 0) {
            numTablesRemaining.addAndGet(numNewTables);
        }
    }

    @Override
    public void startSnapshotTables(int numSnapshottedTables) {
        if (numSnapshottedTables > 0) {
            numTablesRemaining.updateAndGet(current -> Math.max(0, current - numSnapshottedTables));
        }
    }

    @Override
    public SourceEnumeratorMetrics.TableMetrics getTableMetrics(TableId tableId) {
        return tableMetricsMap.computeIfAbsent(
                tableId,
                key -> new DefaultTableMetrics(
                        key.catalog(), key.schema(), key.table(), metricGroup));
    }

    private static class DefaultTableMetrics implements SourceEnumeratorMetrics.TableMetrics {

        private final AtomicInteger numSnapshotSplitsProcessed = new AtomicInteger();
        private final AtomicInteger numSnapshotSplitsRemaining = new AtomicInteger();
        private final AtomicInteger numSnapshotSplitsFinished = new AtomicInteger();
        private final Set<String> remainingSplitIds =
                Collections.newSetFromMap(new ConcurrentHashMap<>());
        private final Set<String> processedSplitIds =
                Collections.newSetFromMap(new ConcurrentHashMap<>());
        private final Set<String> finishedSplitIds =
                Collections.newSetFromMap(new ConcurrentHashMap<>());

        private volatile long snapshotStartTime = UNDEFINED;
        private volatile long snapshotEndTime = UNDEFINED;

        private DefaultTableMetrics(
                String namespace, String schema, String table, MetricGroup parentGroup) {
            MetricGroup tableGroup =
                    parentGroup
                            .addGroup(NAMESPACE_GROUP_KEY, processNull(namespace))
                            .addGroup(SCHEMA_GROUP_KEY, processNull(schema))
                            .addGroup(TABLE_GROUP_KEY, processNull(table));
            tableGroup.gauge(NUM_SNAPSHOT_SPLITS_PROCESSED, numSnapshotSplitsProcessed::get);
            tableGroup.gauge(NUM_SNAPSHOT_SPLITS_REMAINING, numSnapshotSplitsRemaining::get);
            tableGroup.gauge(NUM_SNAPSHOT_SPLITS_FINISHED, numSnapshotSplitsFinished::get);
            tableGroup.gauge(SNAPSHOT_START_TIME, () -> snapshotStartTime);
            tableGroup.gauge(SNAPSHOT_END_TIME, () -> snapshotEndTime);
            snapshotStartTime = System.currentTimeMillis();
        }

        @Override
        public void addNewSplit(String splitId) {
            if (remainingSplitIds.add(splitId)) {
                numSnapshotSplitsRemaining.incrementAndGet();
            }
        }

        @Override
        public void addNewSplits(Collection<String> splitIds) {
            if (splitIds != null) {
                splitIds.forEach(this::addNewSplit);
            }
        }

        @Override
        public void removeRemainingSplit(String splitId) {
            if (remainingSplitIds.remove(splitId)) {
                numSnapshotSplitsRemaining.updateAndGet(current -> Math.max(0, current - 1));
            }
        }

        @Override
        public void addProcessedSplit(String splitId) {
            if (processedSplitIds.add(splitId)) {
                numSnapshotSplitsProcessed.incrementAndGet();
            }
        }

        @Override
        public void removeProcessedSplit(String splitId) {
            if (processedSplitIds.remove(splitId)) {
                numSnapshotSplitsProcessed.updateAndGet(current -> Math.max(0, current - 1));
            }
        }

        @Override
        public void reprocessSplit(String splitId) {
            addNewSplit(splitId);
            removeProcessedSplit(splitId);
        }

        @Override
        public void finishProcessSplit(String splitId) {
            addProcessedSplit(splitId);
            removeRemainingSplit(splitId);
        }

        @Override
        public void tryToMarkSnapshotEndTime() {
            if (numSnapshotSplitsRemaining.get() == 0
                    && numSnapshotSplitsFinished.get() == numSnapshotSplitsProcessed.get()) {
                snapshotEndTime = System.currentTimeMillis();
            }
        }

        @Override
        public void addFinishedSplits(Collection<String> splitIds) {
            if (splitIds != null) {
                splitIds.forEach(this::addFinishedSplit);
            }
        }

        @Override
        public void addFinishedSplit(String splitId) {
            if (finishedSplitIds.add(splitId)) {
                numSnapshotSplitsFinished.incrementAndGet();
                tryToMarkSnapshotEndTime();
            }
        }

        @Override
        public void removeFinishedSplit(String splitId) {
            if (finishedSplitIds.remove(splitId)) {
                numSnapshotSplitsFinished.updateAndGet(current -> Math.max(0, current - 1));
            }
        }

        private static String processNull(String value) {
            return StringUtils.isBlank(value) ? "" : value;
        }
    }
}
