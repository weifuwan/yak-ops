package io.yak.ops.plugin.task.datasync.report;

import io.yak.ops.extract.master.transportor.DataSyncBatchReport;
import io.yak.ops.plugin.task.datasync.DataSyncTableMapping;
import io.yak.ops.plugin.task.datasync.execution.DataSyncExecutionState;
import io.yak.ops.plugin.task.datasync.metrics.DataSyncExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.DataSyncTableMetrics;
import io.yak.ops.plugin.task.datasync.metrics.DataSyncTableSplitMetrics;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Builds the bounded FULL-stage report from the shared Flink REST metric snapshot. */
public final class DataSyncBatchReportBuilder {

    public DataSyncBatchReport build(
            List<DataSyncTableMapping> mappings,
            DataSyncExecutionSnapshot snapshot,
            DataSyncExecutionState state) {
        List<DataSyncTableMapping> safeMappings = mappings == null ? Collections.emptyList() : mappings;
        List<DataSyncTableMetrics> allTables = snapshot == null || snapshot.getTables() == null
                ? Collections.emptyList()
                : snapshot.getTables();
        List<DataSyncTableSplitMetrics> allSplits = snapshot == null || snapshot.getTableSplits() == null
                ? Collections.emptyList()
                : snapshot.getTableSplits();

        List<DataSyncBatchReport.TableResult> results = new ArrayList<>(safeMappings.size());
        for (int index = 0; index < safeMappings.size(); index++) {
            DataSyncTableMapping mapping = safeMappings.get(index);
            List<DataSyncTableMetrics> tables = allTables.stream()
                    .filter(table -> mapping.matchesSourceTable(table.getSourceTable()))
                    .collect(Collectors.toList());
            List<DataSyncTableSplitMetrics> splits = allSplits.stream()
                    .filter(split -> mapping.matchesSourceTable(split.getTableIdentifier()))
                    .collect(Collectors.toList());

            Long readRows = sumKnown(tables.stream()
                    .map(table -> firstNonNull(table.getReadRecords(), table.getSnapshotRecords()))
                    .collect(Collectors.toList()));
            Long committedRows = sumKnown(tables.stream()
                    .map(table -> {
                        Long committed = table.getCommittedRecords();
                        Long read = firstNonNull(table.getReadRecords(), table.getSnapshotRecords());
                        return committed == null
                                        && state == DataSyncExecutionState.FINISHED
                                        && read != null
                                        && read == 0L
                                ? 0L
                                : committed;
                    })
                    .collect(Collectors.toList()));
            Long plannedSplits = sumKnown(splits.stream()
                    .map(DataSyncTableSplitMetrics::getPlannedSplits)
                    .collect(Collectors.toList()));
            Long completedSplits = sumKnown(splits.stream()
                    .map(DataSyncTableSplitMetrics::getCompletedSplits)
                    .collect(Collectors.toList()));

            String status = resolveStatus(state, plannedSplits);
            Integer progress = resolveProgress(status, plannedSplits, completedSplits);
            results.add(DataSyncBatchReport.TableResult.builder()
                    .mappingIndex(index)
                    .step("FULL")
                    .status(status)
                    .progressPercent(progress)
                    .progressUnit("SPLITS")
                    .readRows(readRows)
                    .committedRows(committedRows)
                    .plannedSplits(plannedSplits)
                    .completedSplits(completedSplits)
                    .failureCode(null)
                    .build());
        }

        long observedAt = snapshot == null || snapshot.getCollectedAt() == null
                ? System.currentTimeMillis()
                : snapshot.getCollectedAt();
        return DataSyncBatchReport.builder()
                .version(1)
                .observedAt(Instant.ofEpochMilli(observedAt).toString())
                .tables(results)
                .build();
    }

    private static String resolveStatus(DataSyncExecutionState state, Long plannedSplits) {
        if (state == DataSyncExecutionState.FINISHED) {
            return "FINISHED";
        }
        if (state == DataSyncExecutionState.FAILED) {
            return "FAILED";
        }
        if (state == DataSyncExecutionState.CANCELED) {
            return "CANCELED";
        }
        return plannedSplits != null && plannedSplits > 0L ? "RUNNING" : "WAITING";
    }

    private static Integer resolveProgress(String status, Long plannedSplits, Long completedSplits) {
        if ("FINISHED".equals(status)) {
            return 100;
        }
        if (plannedSplits == null || plannedSplits <= 0L || completedSplits == null) {
            return null;
        }
        return (int) Math.min(99L, (completedSplits * 100L) / plannedSplits);
    }

    private static Long firstNonNull(Long value, Long fallback) {
        return value == null ? fallback : value;
    }

    private static Long sumKnown(List<Long> values) {
        if (values.isEmpty() || values.stream().anyMatch(value -> value == null)) {
            return null;
        }
        long total = 0L;
        for (Long value : values) {
            total += value;
        }
        return total;
    }
}
