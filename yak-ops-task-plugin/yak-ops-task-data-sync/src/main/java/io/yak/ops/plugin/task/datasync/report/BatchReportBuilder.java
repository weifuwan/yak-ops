package io.yak.ops.plugin.task.datasync.report;

import io.yak.ops.extract.master.transportor.DataSyncBatchReport;
import io.yak.ops.plugin.task.datasync.execution.ExecutionState;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;
import io.yak.ops.plugin.task.datasync.metrics.TableSplitMetrics;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Builds the bounded FULL-stage report from the shared Flink REST metric snapshot. */
public final class BatchReportBuilder {

    public DataSyncBatchReport build(
            List<TableMapping> mappings,
            ExecutionSnapshot snapshot,
            ExecutionState state) {
        List<TableMapping> safeMappings = mappings == null ? Collections.emptyList() : mappings;
        List<TableMetrics> allTables = snapshot == null || snapshot.getTables() == null
                ? Collections.emptyList()
                : snapshot.getTables();
        List<TableSplitMetrics> allSplits = snapshot == null || snapshot.getTableSplits() == null
                ? Collections.emptyList()
                : snapshot.getTableSplits();

        List<DataSyncBatchReport.TableResult> results = new ArrayList<>(safeMappings.size());
        for (int index = 0; index < safeMappings.size(); index++) {
            TableMapping mapping = safeMappings.get(index);
            List<TableMetrics> tables = allTables.stream()
                    .filter(table -> mapping.matchesSourceTable(table.getSourceTable()))
                    .collect(Collectors.toList());
            List<TableSplitMetrics> splits = allSplits.stream()
                    .filter(split -> mapping.matchesSourceTable(split.getTableIdentifier()))
                    .collect(Collectors.toList());

            Long readRows = sumKnown(tables.stream()
                    .map(table -> firstNonNull(table.getReadRecords(), table.getSnapshotRecords()))
                    .collect(Collectors.toList()));
            Long committedRows = sumKnown(tables.stream()
                    .map(table -> {
                        Long committed = table.getCommittedRecords();
                        if (committed != null) {
                            return committed;
                        }
                        Long read = firstNonNull(table.getReadRecords(), table.getSnapshotRecords());
                        if (state == ExecutionState.FINISHED && Long.valueOf(0L).equals(read)) {
                            return Long.valueOf(0L);
                        }
                        return null;
                    })
                    .collect(Collectors.toList()));
            Long plannedSplits = sumKnown(splits.stream()
                    .map(TableSplitMetrics::getPlannedSplits)
                    .collect(Collectors.toList()));
            Long completedSplits = sumKnown(splits.stream()
                    .map(TableSplitMetrics::getCompletedSplits)
                    .collect(Collectors.toList()));

            StageStatus status = resolveStatus(state, plannedSplits);
            Integer progress = resolveProgress(status, plannedSplits, completedSplits);
            results.add(DataSyncBatchReport.TableResult.builder()
                    .mappingIndex(index)
                    .step("FULL")
                    .status(status.name())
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

    private static StageStatus resolveStatus(ExecutionState state, Long plannedSplits) {
        if (state == ExecutionState.FINISHED) {
            return StageStatus.FINISHED;
        }
        if (state == ExecutionState.FAILED) {
            return StageStatus.FAILED;
        }
        if (state == ExecutionState.CANCELED) {
            return StageStatus.CANCELED;
        }
        return plannedSplits != null && plannedSplits > 0L ? StageStatus.RUNNING : StageStatus.WAITING;
    }

    private static Integer resolveProgress(StageStatus status, Long plannedSplits, Long completedSplits) {
        if (status == StageStatus.FINISHED) {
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
