package io.yak.ops.plugin.task.datasync.metrics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Merges partial BATCH samples without replacing previously observed counters with unknown values. */
public final class ExecutionSnapshotMerger {

    private ExecutionSnapshotMerger() {
    }

    public static ExecutionSnapshot mergeBatchMetrics(
            ExecutionSnapshot current, ExecutionSnapshot previous) {
        boolean completeCurrentSample =
                current.getReadRecords() != null && current.getCommittedRecords() != null;
        return current.toBuilder()
                .readRecords(firstNonNull(current.getReadRecords(), previous.getReadRecords()))
                .snapshotRecords(firstNonNull(current.getSnapshotRecords(), previous.getSnapshotRecords()))
                .incrementalRecords(firstNonNull(current.getIncrementalRecords(), previous.getIncrementalRecords()))
                .insertRecords(firstNonNull(current.getInsertRecords(), previous.getInsertRecords()))
                .updateRecords(firstNonNull(current.getUpdateRecords(), previous.getUpdateRecords()))
                .deleteRecords(firstNonNull(current.getDeleteRecords(), previous.getDeleteRecords()))
                .committedRecords(firstNonNull(current.getCommittedRecords(), previous.getCommittedRecords()))
                .ddlEvents(firstNonNull(current.getDdlEvents(), previous.getDdlEvents()))
                .errorRecords(firstNonNull(current.getErrorRecords(), previous.getErrorRecords()))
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
                .tables(mergeTableMetrics(current.getTables(), previous.getTables()))
                .metricsState(completeCurrentSample ? current.getMetricsState() : "PARTIAL")
                .build();
    }

    private static List<TableMetrics> mergeTableMetrics(
            List<TableMetrics> current, List<TableMetrics> previous) {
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
                merged.add(previousTable == null ? table : mergeTableMetric(table, previousTable));
            }
        }
        for (TableMetrics previousTable : previousByTable.values()) {
            merged.add(copyTableMetric(previousTable, "PARTIAL"));
        }
        return merged;
    }

    private static TableMetrics mergeTableMetric(TableMetrics current, TableMetrics previous) {
        boolean completeCurrentSample =
                current.getReadRecords() != null && current.getCommittedRecords() != null;
        return TableMetrics.builder()
                .sourceTable(current.getSourceTable() != null
                        ? current.getSourceTable() : previous.getSourceTable())
                .sinkTable(current.getSinkTable() != null
                        ? current.getSinkTable() : previous.getSinkTable())
                .metricsState(completeCurrentSample ? current.getMetricsState() : "PARTIAL")
                .readRecords(firstNonNull(current.getReadRecords(), previous.getReadRecords()))
                .snapshotRecords(firstNonNull(current.getSnapshotRecords(), previous.getSnapshotRecords()))
                .incrementalRecords(firstNonNull(current.getIncrementalRecords(), previous.getIncrementalRecords()))
                .insertRecords(firstNonNull(current.getInsertRecords(), previous.getInsertRecords()))
                .updateRecords(firstNonNull(current.getUpdateRecords(), previous.getUpdateRecords()))
                .deleteRecords(firstNonNull(current.getDeleteRecords(), previous.getDeleteRecords()))
                .committedRecords(firstNonNull(current.getCommittedRecords(), previous.getCommittedRecords()))
                .ddlEvents(firstNonNull(current.getDdlEvents(), previous.getDdlEvents()))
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
                                .plannedSplits(firstNonNull(
                                        split.getPlannedSplits(), previousSplit.getPlannedSplits()))
                                .completedSplits(firstNonNull(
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

    private static Long firstNonNull(Long current, Long previous) {
        return current != null ? current : previous;
    }
}
