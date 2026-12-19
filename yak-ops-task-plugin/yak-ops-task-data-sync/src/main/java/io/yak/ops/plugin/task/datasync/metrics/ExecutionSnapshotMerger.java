package io.yak.ops.plugin.task.datasync.metrics;

import io.yak.ops.common.enums.DataSyncMetricsState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BinaryOperator;

/** Batch counters are monotonic. Streaming counters may reset after a Flink restart. */
public final class ExecutionSnapshotMerger {

    private ExecutionSnapshotMerger() {
    }

    public static ExecutionSnapshot mergeBatchMetrics(
            ExecutionSnapshot current, ExecutionSnapshot previous) {
        return merge(current, previous, ExecutionSnapshotMerger::maxCounter);
    }

    public static ExecutionSnapshot mergePartialStreamMetrics(
            ExecutionSnapshot current, ExecutionSnapshot previous) {
        return merge(current, previous, (value, fallback) -> value == null ? fallback : value);
    }

    private static ExecutionSnapshot merge(
            ExecutionSnapshot current, ExecutionSnapshot previous, BinaryOperator<Long> counter) {
        boolean completeCurrentSample =
                current.getReadRecords() != null && current.getCommittedRecords() != null;
        return current.toBuilder()
                .readRecords(counter.apply(current.getReadRecords(), previous.getReadRecords()))
                .snapshotRecords(counter.apply(current.getSnapshotRecords(), previous.getSnapshotRecords()))
                .incrementalRecords(counter.apply(current.getIncrementalRecords(), previous.getIncrementalRecords()))
                .insertRecords(counter.apply(current.getInsertRecords(), previous.getInsertRecords()))
                .updateRecords(counter.apply(current.getUpdateRecords(), previous.getUpdateRecords()))
                .deleteRecords(counter.apply(current.getDeleteRecords(), previous.getDeleteRecords()))
                .committedRecords(counter.apply(current.getCommittedRecords(), previous.getCommittedRecords()))
                .ddlEvents(counter.apply(current.getDdlEvents(), previous.getDdlEvents()))
                .errorRecords(counter.apply(current.getErrorRecords(), previous.getErrorRecords()))
                .snapshotting(current.getSnapshotting() != null
                        ? current.getSnapshotting() : previous.getSnapshotting())
                .streamReading(current.getStreamReading() != null
                        ? current.getStreamReading() : previous.getStreamReading())
                .sourceTablesTotal(current.getSourceTablesTotal() != null
                        ? current.getSourceTablesTotal() : previous.getSourceTablesTotal())
                .schemaTablesPrepared(current.getSchemaTablesPrepared() != null
                        ? current.getSchemaTablesPrepared() : previous.getSchemaTablesPrepared())
                .schemaPreparedTables(preferNonEmpty(
                        current.getSchemaPreparedTables(), previous.getSchemaPreparedTables()))
                .tableSplits(mergeTableSplits(current.getTableSplits(), previous.getTableSplits()))
                .tables(mergeTableMetrics(current.getTables(), previous.getTables(), counter))
                .metricsState(completeCurrentSample ? current.getMetricsState() : DataSyncMetricsState.PARTIAL.name())
                .build();
    }

    private static List<TableMetrics> mergeTableMetrics(
            List<TableMetrics> current, List<TableMetrics> previous, BinaryOperator<Long> counter) {
        Map<String, TableMetrics> previousByTable = new LinkedHashMap<>();
        if (previous != null) {
            for (TableMetrics table : previous) {
                previousByTable.put(tableMetricKey(table), table);
            }
        }

        List<TableMetrics> merged = new ArrayList<>();
        if (current != null) {
            for (TableMetrics table : current) {
                TableMetrics previousTable = previousByTable.remove(tableMetricKey(table));
                merged.add(previousTable == null ? table : mergeTableMetric(table, previousTable, counter));
            }
        }
        for (TableMetrics previousTable : previousByTable.values()) {
            merged.add(copyTableMetric(previousTable, DataSyncMetricsState.PARTIAL.name()));
        }
        return merged;
    }

    private static TableMetrics mergeTableMetric(
            TableMetrics current, TableMetrics previous, BinaryOperator<Long> counter) {
        boolean completeCurrentSample =
                current.getReadRecords() != null && current.getCommittedRecords() != null;
        return TableMetrics.builder()
                .sourceTable(current.getSourceTable() != null
                        ? current.getSourceTable() : previous.getSourceTable())
                .sinkTable(current.getSinkTable() != null
                        ? current.getSinkTable() : previous.getSinkTable())
                .metricsState(completeCurrentSample ? current.getMetricsState() : DataSyncMetricsState.PARTIAL.name())
                .readRecords(counter.apply(current.getReadRecords(), previous.getReadRecords()))
                .snapshotRecords(counter.apply(current.getSnapshotRecords(), previous.getSnapshotRecords()))
                .incrementalRecords(counter.apply(current.getIncrementalRecords(), previous.getIncrementalRecords()))
                .insertRecords(counter.apply(current.getInsertRecords(), previous.getInsertRecords()))
                .updateRecords(counter.apply(current.getUpdateRecords(), previous.getUpdateRecords()))
                .deleteRecords(counter.apply(current.getDeleteRecords(), previous.getDeleteRecords()))
                .committedRecords(counter.apply(current.getCommittedRecords(), previous.getCommittedRecords()))
                .ddlEvents(counter.apply(current.getDdlEvents(), previous.getDdlEvents()))
                .build();
    }

    private static TableMetrics copyTableMetric(TableMetrics table, String metricsState) {
        return TableMetrics.builder()
                .sourceTable(table.getSourceTable())
                .sinkTable(table.getSinkTable())
                .metricsState(metricsState)
                .readRecords(table.getReadRecords())
                .snapshotRecords(table.getSnapshotRecords())
                .incrementalRecords(table.getIncrementalRecords())
                .insertRecords(table.getInsertRecords())
                .updateRecords(table.getUpdateRecords())
                .deleteRecords(table.getDeleteRecords())
                .committedRecords(table.getCommittedRecords())
                .ddlEvents(table.getDdlEvents())
                .build();
    }

    private static List<TableSplitMetrics> mergeTableSplits(
            List<TableSplitMetrics> current, List<TableSplitMetrics> previous) {
        Map<String, TableSplitMetrics> previousByTable = new LinkedHashMap<>();
        if (previous != null) {
            for (TableSplitMetrics split : previous) {
                previousByTable.put(split.getTableIdentifier(), split);
            }
        }

        List<TableSplitMetrics> merged = new ArrayList<>();
        if (current != null) {
            for (TableSplitMetrics split : current) {
                TableSplitMetrics previousSplit = previousByTable.remove(split.getTableIdentifier());
                merged.add(previousSplit == null
                        ? split
                        : TableSplitMetrics.builder()
                                .tableIdentifier(split.getTableIdentifier())
                                .plannedSplits(maxCounter(
                                        split.getPlannedSplits(), previousSplit.getPlannedSplits()))
                                .completedSplits(maxCounter(
                                        split.getCompletedSplits(), previousSplit.getCompletedSplits()))
                                .build());
            }
        }
        merged.addAll(previousByTable.values());
        return merged;
    }

    private static String tableMetricKey(TableMetrics table) {
        String source = String.valueOf(table.getSourceTable());
        String sink = String.valueOf(table.getSinkTable());
        return source.length() + ":" + source + sink.length() + ":" + sink;
    }

    private static List<String> preferNonEmpty(List<String> current, List<String> previous) {
        return current != null && !current.isEmpty()
                ? current
                : previous == null ? java.util.Collections.emptyList() : previous;
    }

    /**
     * Batch counters are cumulative for one Flink execution and must never move backwards
     * when the REST metric cache returns an older sample.
     */
    private static Long maxCounter(Long current, Long previous) {
        if (current == null) {
            return previous;
        }
        if (previous == null) {
            return current;
        }
        return Math.max(current, previous);
    }
}
