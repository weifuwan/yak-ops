package io.yak.ops.plugin.task.datasync.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;

import org.junit.jupiter.api.Test;

class ExecutionSnapshotMergerTest {

    @Test
    void fillsOnlyMissingStreamCountersAndKeepsFreshResetValues() {
        ExecutionSnapshot previous = ExecutionSnapshot.builder()
                .readRecords(100L).committedRecords(99L).metricsState("AVAILABLE")
                .tables(Collections.singletonList(TableMetrics.builder()
                        .sourceTable("db.orders").readRecords(100L).committedRecords(99L).build())).build();
        ExecutionSnapshot current = ExecutionSnapshot.builder()
                .committedRecords(0L).metricsState("PARTIAL")
                .tables(Collections.singletonList(TableMetrics.builder()
                        .sourceTable("db.orders").committedRecords(0L).build())).build();

        ExecutionSnapshot result = ExecutionSnapshotMerger.mergePartialStreamMetrics(current, previous);
        assertEquals(100L, result.getReadRecords());
        assertEquals(0L, result.getCommittedRecords());
        assertEquals(100L, result.getTables().get(0).getReadRecords());
        assertEquals(0L, result.getTables().get(0).getCommittedRecords());
        assertEquals("PARTIAL", result.getTables().get(0).getMetricsState());
    }

    @Test
    void doesNotAllowAnOlderZeroSampleToMoveBatchCountersBackwards() {
        TableMetrics previousTable = TableMetrics.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders")
                .metricsState("AVAILABLE")
                .readRecords(2_006L)
                .snapshotRecords(2_006L)
                .incrementalRecords(0L)
                .insertRecords(0L)
                .updateRecords(0L)
                .deleteRecords(0L)
                .committedRecords(2_006L)
                .ddlEvents(0L)
                .build();
        ExecutionSnapshot previous = ExecutionSnapshot.builder()
                .readRecords(2_006L)
                .snapshotRecords(2_006L)
                .incrementalRecords(0L)
                .insertRecords(0L)
                .updateRecords(0L)
                .deleteRecords(0L)
                .committedRecords(2_006L)
                .ddlEvents(0L)
                .errorRecords(0L)
                .metricsState("AVAILABLE")
                .tables(Collections.singletonList(previousTable))
                .tableSplits(Collections.singletonList(TableSplitMetrics.builder()
                        .tableIdentifier("source_db.orders")
                        .plannedSplits(1L)
                        .completedSplits(1L)
                        .build()))
                .build();

        TableMetrics staleTable = TableMetrics.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders")
                .metricsState("AVAILABLE")
                .readRecords(0L)
                .snapshotRecords(0L)
                .incrementalRecords(0L)
                .insertRecords(0L)
                .updateRecords(0L)
                .deleteRecords(0L)
                .committedRecords(0L)
                .ddlEvents(0L)
                .build();
        ExecutionSnapshot stale = ExecutionSnapshot.builder()
                .readRecords(0L)
                .snapshotRecords(0L)
                .incrementalRecords(0L)
                .insertRecords(0L)
                .updateRecords(0L)
                .deleteRecords(0L)
                .committedRecords(0L)
                .ddlEvents(0L)
                .errorRecords(0L)
                .metricsState("AVAILABLE")
                .tables(Collections.singletonList(staleTable))
                .tableSplits(Collections.singletonList(TableSplitMetrics.builder()
                        .tableIdentifier("source_db.orders")
                        .plannedSplits(0L)
                        .completedSplits(0L)
                        .build()))
                .build();

        ExecutionSnapshot merged = ExecutionSnapshotMerger.mergeBatchMetrics(stale, previous);

        assertEquals(2_006L, merged.getReadRecords());
        assertEquals(2_006L, merged.getSnapshotRecords());
        assertEquals(2_006L, merged.getCommittedRecords());
        assertEquals(2_006L, merged.getTables().get(0).getReadRecords());
        assertEquals(2_006L, merged.getTables().get(0).getSnapshotRecords());
        assertEquals(2_006L, merged.getTables().get(0).getCommittedRecords());
        assertEquals(1L, merged.getTableSplits().get(0).getPlannedSplits());
        assertEquals(1L, merged.getTableSplits().get(0).getCompletedSplits());
        assertEquals("AVAILABLE", merged.getMetricsState());
    }

    @Test
    void acceptsNewerHigherBatchCounterValues() {
        ExecutionSnapshot previous = ExecutionSnapshot.builder()
                .readRecords(2_006L)
                .snapshotRecords(2_006L)
                .committedRecords(2_006L)
                .metricsState("AVAILABLE")
                .build();
        ExecutionSnapshot current = ExecutionSnapshot.builder()
                .readRecords(2_008L)
                .snapshotRecords(2_008L)
                .committedRecords(2_008L)
                .metricsState("AVAILABLE")
                .build();

        ExecutionSnapshot merged = ExecutionSnapshotMerger.mergeBatchMetrics(current, previous);

        assertEquals(2_008L, merged.getReadRecords());
        assertEquals(2_008L, merged.getSnapshotRecords());
        assertEquals(2_008L, merged.getCommittedRecords());
    }
}
