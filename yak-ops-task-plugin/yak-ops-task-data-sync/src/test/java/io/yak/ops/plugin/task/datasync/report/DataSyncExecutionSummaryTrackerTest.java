package io.yak.ops.plugin.task.datasync.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.yak.ops.extract.master.transportor.DataSyncExecutionSummary;
import io.yak.ops.plugin.task.datasync.execution.ExecutionState;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;
import io.yak.ops.plugin.task.datasync.metrics.TableSplitMetrics;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

class DataSyncExecutionSummaryTrackerTest {

    private static ExecutionSummaryTracker databaseTracker() {
        TableMapping database = TableMapping.builder()
                .sourceTable("db.custom.\\.*")
                .sinkTable("target.<>")
                .databaseScope(true)
                .build();
        return new ExecutionSummaryTracker(List.of(database), false);
    }

    @Test
    void reportsDatabaseSchemaAndSnapshotsConcurrentlyByPhysicalTable() {
        ExecutionSummaryTracker tracker = databaseTracker();
        ExecutionSnapshot sample = ExecutionSnapshot.builder()
                .snapshotting(true).streamReading(false)
                .schemaTablesPrepared(2).sourceTablesTotal(3)
                .tableSplits(List.of(
                        TableSplitMetrics.builder().tableIdentifier("db.custom.a")
                                .plannedSplits(2L).completedSplits(2L).build(),
                        TableSplitMetrics.builder().tableIdentifier("db.custom.b")
                                .plannedSplits(3L).completedSplits(1L).build()))
                .build();

        DataSyncExecutionSummary summary = tracker.update(sample, ExecutionState.RUNNING, null);
        assertEquals("SNAPSHOT", summary.getPhase());
        assertEquals(1, summary.getTables().size());
        assertEquals("RUNNING", summary.getStages().get(0).getStatus());
        assertEquals(66, summary.getStages().get(0).getProgressPercent());
        assertEquals("RUNNING", summary.getStages().get(1).getStatus());
        assertEquals("TABLES", summary.getStages().get(1).getProgressUnit());
        assertEquals(1, summary.getStages().get(1).getCompletedTables());
        assertEquals(3, summary.getStages().get(1).getPlannedTables());
        assertEquals(33, summary.getStages().get(1).getProgressPercent());
        assertEquals("WAITING", summary.getStages().get(2).getStatus());

        ExecutionSnapshot assigned = sample.toBuilder().snapshotting(false).build();
        assertEquals("SNAPSHOT", tracker.update(assigned, ExecutionState.RUNNING, null).getPhase());
        DataSyncExecutionSummary streaming = tracker.update(
                assigned.toBuilder().streamReading(true).build(), ExecutionState.RUNNING, null);
        assertEquals(100, streaming.getStages().get(0).getProgressPercent());
        assertEquals(100, streaming.getStages().get(1).getProgressPercent());
        assertEquals("RUNNING", streaming.getStages().get(2).getStatus());
        assertNull(streaming.getStages().get(2).getProgressPercent());
    }

    @Test
    void doesNotUseDiscoveredSplitsAsTheDatabaseTotal() {
        ExecutionSnapshot sample = ExecutionSnapshot.builder()
                .snapshotting(true)
                .tableSplits(List.of(TableSplitMetrics.builder().tableIdentifier("db.custom.a")
                        .plannedSplits(1L).completedSplits(1L).build()))
                .build();
        DataSyncExecutionSummary summary = databaseTracker().update(sample, ExecutionState.RUNNING, null);
        assertNull(summary.getStages().get(0).getProgressPercent());
        assertNull(summary.getStages().get(1).getProgressPercent());
        assertEquals(1, summary.getStages().get(1).getCompletedTables());
    }

    @Test
    void advancesSchemaSnapshotHandoffAndStreamingStages() {
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();
        ExecutionSummaryTracker tracker =
                new ExecutionSummaryTracker(Collections.singletonList(mapping), false);

        DataSyncExecutionSummary initializing = tracker.update(
                snapshot(true, false, 0, Collections.emptyList(), 0L, 0L, 0L, 10L, 0L),
                ExecutionState.RUNNING,
                null);
        assertEquals("INITIALIZING", initializing.getPhase());
        assertEquals("RUNNING", initializing.getStages().get(0).getStatus());
        assertEquals("WAITING", initializing.getStages().get(1).getStatus());
        assertEquals("WAITING", initializing.getStages().get(2).getStatus());

        DataSyncExecutionSummary snapshotting = tracker.update(
                snapshot(true, false, 1, List.of("target_db.orders_target"),
                        12L, 0L, 12L, 10L, 4L),
                ExecutionState.RUNNING,
                null);
        assertEquals("SNAPSHOT", snapshotting.getPhase());
        assertEquals("FINISHED", snapshotting.getStages().get(0).getStatus());
        assertEquals("RUNNING", snapshotting.getStages().get(1).getStatus());
        assertEquals(40, snapshotting.getStages().get(1).getProgressPercent());
        assertEquals("WAITING", snapshotting.getStages().get(2).getStatus());

        DataSyncExecutionSummary handoff = tracker.update(
                snapshot(false, false, 1, List.of("target_db.orders_target"),
                        12L, 0L, 12L, 10L, 10L),
                ExecutionState.RUNNING,
                null);
        assertEquals("HANDOFF", handoff.getPhase());
        assertEquals("FINISHED", handoff.getStages().get(1).getStatus());
        assertEquals("RUNNING", handoff.getStages().get(2).getStatus());
        assertEquals(12L, handoff.getStages().get(1).getCommittedRows());

        DataSyncExecutionSummary streaming = tracker.update(
                snapshot(false, true, 1, List.of("target_db.orders_target"),
                        12L, 3L, 15L, 10L, 10L),
                ExecutionState.RUNNING,
                null);
        assertEquals("STREAMING", streaming.getPhase());
        assertEquals("RUNNING", streaming.getStages().get(2).getStatus());
        assertEquals(3L, streaming.getStages().get(2).getReadRows());
        assertEquals(3L, streaming.getStages().get(2).getCommittedRows());

        DataSyncExecutionSummary finished = tracker.update(
                snapshot(false, true, 1, List.of("target_db.orders_target"),
                        12L, 3L, 15L, 10L, 10L),
                ExecutionState.FINISHED,
                null);
        assertEquals("FINISHED", finished.getStages().get(0).getStatus());
        assertEquals("FINISHED", finished.getStages().get(1).getStatus());
        assertEquals("FINISHED", finished.getStages().get(2).getStatus());
        assertEquals(100, finished.getStages().get(2).getProgressPercent());
    }

    @Test
    void keepsIncrementalCommitCountUnknownWhenFirstObservationIsAlreadyStreaming() {
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();
        ExecutionSummaryTracker tracker =
                new ExecutionSummaryTracker(List.of(mapping), false);

        DataSyncExecutionSummary first = tracker.update(
                snapshot(false, true, 1, List.of("target_db.orders_target"),
                        12L, 3L, 15L, 10L, 10L),
                ExecutionState.RUNNING,
                null);

        assertEquals("STREAMING", first.getPhase());
        assertNull(first.getStages().get(1).getCommittedRows());
        assertNull(first.getStages().get(2).getCommittedRows());

        DataSyncExecutionSummary next = tracker.update(
                snapshot(false, true, 1, List.of("target_db.orders_target"),
                        12L, 8L, 20L, 10L, 10L),
                ExecutionState.RUNNING,
                null);
        assertNull(next.getStages().get(2).getCommittedRows());
    }

    @Test
    void reportsFailureInTheStageThatWasRunning() {
        TableMapping mapping = TableMapping.builder()
                .sourceTable("source_db.orders")
                .sinkTable("target_db.orders_target")
                .build();
        ExecutionSummaryTracker tracker =
                new ExecutionSummaryTracker(List.of(mapping), false);

        tracker.update(
                snapshot(true, false, 1, List.of("target_db.orders_target"),
                        12L, 0L, 12L, 10L, 4L),
                ExecutionState.RUNNING,
                null);
        DataSyncExecutionSummary failed = tracker.update(
                snapshot(true, false, 1, List.of("target_db.orders_target"),
                        12L, 0L, 12L, 10L, 4L),
                ExecutionState.FAILED,
                null);

        assertEquals("FINISHED", failed.getStages().get(0).getStatus());
        assertEquals("FAILED", failed.getStages().get(1).getStatus());
        assertEquals("WAITING", failed.getStages().get(2).getStatus());
    }

    @Test
    void preservesPartialCounterTotalsAndRequiresCompleteSplitTotals() {
        TableMapping firstMapping = TableMapping.builder()
                .sourceTable("source_db.first")
                .sinkTable("target_db.first")
                .build();
        TableMapping secondMapping = TableMapping.builder()
                .sourceTable("source_db.second")
                .sinkTable("target_db.second")
                .build();
        ExecutionSummaryTracker tracker =
                new ExecutionSummaryTracker(List.of(firstMapping, secondMapping), false);

        ExecutionSnapshot observed = ExecutionSnapshot.builder()
                .collectedAt(System.currentTimeMillis())
                .metricsState("AVAILABLE")
                .snapshotting(true)
                .streamReading(false)
                .sourceTablesTotal(2)
                .schemaTablesPrepared(2)
                .schemaPreparedTables(List.of("target_db.first", "target_db.second"))
                .tables(List.of(
                        TableMetrics.builder()
                                .sourceTable("source_db.first")
                                .sinkTable("target_db.first")
                                .snapshotRecords(5L)
                                .build(),
                        TableMetrics.builder()
                                .sourceTable("source_db.second")
                                .sinkTable("target_db.second")
                                .committedRecords(3L)
                                .build()))
                .tableSplits(List.of(
                        TableSplitMetrics.builder()
                                .tableIdentifier("source_db.first")
                                .plannedSplits(10L)
                                .completedSplits(5L)
                                .build(),
                        TableSplitMetrics.builder()
                                .tableIdentifier("source_db.second")
                                .plannedSplits(10L)
                                .build()))
                .build();

        DataSyncExecutionSummary summary = tracker.update(
                observed, ExecutionState.RUNNING, null);
        DataSyncExecutionSummary.StageResult schema = summary.getStages().get(0);
        DataSyncExecutionSummary.StageResult full = summary.getStages().get(1);

        assertEquals(2, schema.getPlannedTables());
        assertEquals(2, schema.getCompletedTables());
        assertEquals(100, schema.getProgressPercent());
        assertEquals("SNAPSHOT", summary.getPhase());
        assertEquals(5L, full.getReadRows());
        assertEquals(3L, full.getCommittedRows());
        assertEquals(20L, full.getPlannedSplits());
        assertNull(full.getCompletedSplits());
        assertNull(full.getProgressPercent());
    }

    private static ExecutionSnapshot snapshot(
            boolean snapshotting,
            boolean streamReading,
            int preparedTables,
            List<String> preparedTableNames,
            long snapshotRows,
            long incrementalRows,
            long committedRows,
            long plannedSplits,
            long completedSplits) {
        return ExecutionSnapshot.builder()
                .collectedAt(System.currentTimeMillis())
                .metricsState("AVAILABLE")
                .snapshotting(snapshotting)
                .streamReading(streamReading)
                .sourceTablesTotal(1)
                .schemaTablesPrepared(preparedTables)
                .schemaPreparedTables(preparedTableNames)
                .tableSplits(Collections.singletonList(TableSplitMetrics.builder()
                        .tableIdentifier("source_db.orders")
                        .plannedSplits(plannedSplits)
                        .completedSplits(completedSplits)
                        .build()))
                .tables(Collections.singletonList(TableMetrics.builder()
                        .sourceTable("source_db.orders")
                        .sinkTable("target_db.orders_target")
                        .snapshotRecords(snapshotRows)
                        .incrementalRecords(incrementalRows)
                        .committedRecords(committedRows)
                        .readRecords(snapshotRows + incrementalRows)
                        .build()))
                .build();
    }
}
