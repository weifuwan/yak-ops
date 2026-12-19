package io.yak.ops.plugin.task.datasync.report;

import io.yak.ops.extract.master.transportor.DataSyncExecutionSummary;
import io.yak.ops.plugin.task.datasync.execution.ExecutionState;
import io.yak.ops.plugin.task.datasync.execution.RecoveryPointSnapshot;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.TableMetrics;
import io.yak.ops.plugin.task.datasync.metrics.TableSplitMetrics;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Tracks realtime CDC execution phases and builds the stable three-stage report.
 *
 * <p>Phase transitions are monotonic. The committed-row baseline is captured once at the
 * snapshot-to-streaming handoff so incremental counts are never inferred from an unknown boundary.
 */
public final class ExecutionSummaryTracker {

    private final List<TableMapping> mappings;
    private final boolean restored;
    private final Map<Integer, Long> fullCommittedRows = new HashMap<>();

    private Phase phase = Phase.INITIALIZING;
    private boolean fullSnapshotFrozen;

    public ExecutionSummaryTracker(List<TableMapping> mappings, boolean restored) {
        this.mappings = mappings == null ? List.of() : List.copyOf(mappings);
        this.restored = restored;
    }

    public DataSyncExecutionSummary update(
            ExecutionSnapshot snapshot,
            ExecutionState executionState,
            RecoveryPointSnapshot recoveryPoint) {
        ExecutionSnapshot observed = snapshot == null
                ? ExecutionSnapshot.builder().build()
                : snapshot;
        List<TableMetrics> tables = observed.getTables() == null ? List.of() : observed.getTables();
        List<TableSplitMetrics> splits = observed.getTableSplits() == null
                ? List.of()
                : observed.getTableSplits();

        if (mappings.size() == 1 && mappings.get(0).isDatabaseScope()) {
            return databaseSummary(observed, executionState, recoveryPoint, tables, splits);
        }

        List<TableObservation> observations = observeTables(observed, executionState, tables, splits);
        int completedSchemaTables = (int) observations.stream()
                .filter(TableObservation::schemaPrepared)
                .count();
        boolean schemaComplete = !mappings.isEmpty() && completedSchemaTables == mappings.size();

        Phase previousPhase = phase;
        advancePhase(observed, schemaComplete, executionState);
        boolean fullComplete = phase.hasReached(Phase.HANDOFF)
                || executionState == ExecutionState.FINISHED;
        freezeFullSnapshot(observations, previousPhase, fullComplete);

        StageStatuses statuses = resolveStatuses(schemaComplete, fullComplete, executionState);
        List<DataSyncExecutionSummary.TableStages> tableStages = new ArrayList<>(observations.size());
        List<DataSyncExecutionSummary.StageResult> fullTableStages = new ArrayList<>(observations.size());
        List<DataSyncExecutionSummary.StageResult> incrementalTableStages =
                new ArrayList<>(observations.size());

        for (TableObservation observation : observations) {
            DataSyncExecutionSummary.StageResult schema = schemaTableStage(
                    observation.schemaPrepared(), executionState);
            DataSyncExecutionSummary.StageResult full = fullTableStage(
                    observation, statuses.full());
            DataSyncExecutionSummary.StageResult incremental = incrementalTableStage(
                    observation, fullComplete, statuses.incremental());

            tableStages.add(DataSyncExecutionSummary.TableStages.builder()
                    .mappingIndex(observation.mappingIndex())
                    .stages(List.of(schema, full, incremental))
                    .build());
            fullTableStages.add(full);
            incrementalTableStages.add(incremental);
        }

        DataSyncExecutionSummary.StageResult schema = schemaStage(
                mappings.size(), completedSchemaTables, statuses.schema());
        DataSyncExecutionSummary.StageResult full = aggregateFullStage(
                fullTableStages, statuses.full());
        DataSyncExecutionSummary.StageResult incremental = aggregateIncrementalStage(
                incrementalTableStages, statuses.incremental());

        return report(observed, recoveryPoint, List.of(schema, full, incremental), tableStages);
    }

    private DataSyncExecutionSummary report(
            ExecutionSnapshot observed,
            RecoveryPointSnapshot recoveryPoint,
            List<DataSyncExecutionSummary.StageResult> stages,
            List<DataSyncExecutionSummary.TableStages> tableStages) {
        Long completedCheckpoint = checkpointId(recoveryPoint);
        Long handoffCheckpoint = phase.hasReached(Phase.HANDOFF) ? completedCheckpoint : null;
        long observedAt = observed.getCollectedAt() == null
                ? System.currentTimeMillis()
                : observed.getCollectedAt();

        return DataSyncExecutionSummary.builder()
                .version(3)
                .observedAt(Instant.ofEpochMilli(observedAt).toString())
                .generation(restored ? 1 : 0)
                .restored(restored)
                .counterScope("GENERATION")
                .phase(phase.name())
                .checkpoints(DataSyncExecutionSummary.Checkpoints.builder()
                        .handoffId(handoffCheckpoint)
                        .completedId(completedCheckpoint)
                        .build())
                .stages(stages)
                .tables(tableStages)
                .build();
    }

    // A database route has one mapping, but the enumerator discovers many physical tables.
    private DataSyncExecutionSummary databaseSummary(
            ExecutionSnapshot snapshot,
            ExecutionState state,
            RecoveryPointSnapshot recoveryPoint,
            List<TableMetrics> tables,
            List<TableSplitMetrics> splits) {
        TableMapping route = mappings.get(0);
        Integer total = snapshot.getSourceTablesTotal();
        if (total != null && total <= 0) {
            total = null;
        }
        int prepared = snapshot.getSchemaTablesPrepared() == null ? 0 : snapshot.getSchemaTablesPrepared();
        int written = (int) tables.stream()
                .filter(table -> table.getCommittedRecords() != null && table.getCommittedRecords() > 0)
                .count();
        prepared = Math.max(prepared, written);

        // numTablesSnapshotted counts assigned tables. Completion requires all their splits to finish.
        int finished = (int) splits.stream()
                .filter(split -> split.getPlannedSplits() != null && split.getPlannedSplits() > 0
                        && split.getPlannedSplits().equals(split.getCompletedSplits()))
                .count();
        Phase previous = phase;
        if (state == ExecutionState.FINISHED || Boolean.TRUE.equals(snapshot.getStreamReading())) {
            phase = Phase.STREAMING;
        } else if (total != null && finished == total && Boolean.FALSE.equals(snapshot.getSnapshotting())) {
            phase = phase.advanceTo(Phase.HANDOFF);
        } else if (Boolean.TRUE.equals(snapshot.getSnapshotting()) || finished > 0 || written > 0
                || (snapshot.getSnapshotRecords() != null && snapshot.getSnapshotRecords() > 0)) {
            phase = phase.advanceTo(Phase.SNAPSHOT);
        }

        boolean streaming = phase == Phase.STREAMING;
        boolean fullDone = phase.hasReached(Phase.HANDOFF);
        boolean schemaDone = streaming || (total != null && prepared >= total);
        StageStatus fullStatus = fullDone ? StageStatus.FINISHED
                : terminalStatus(state, phase == Phase.SNAPSHOT ? StageStatus.RUNNING : StageStatus.WAITING);
        StageStatus streamStatus = state == ExecutionState.FINISHED ? StageStatus.FINISHED
                : streaming ? terminalStatus(state, StageStatus.RUNNING) : StageStatus.WAITING;

        TableObservation observation = new TableObservation(0, schemaDone,
                aggregateTableMetrics(route, tables), aggregateSplitMetrics(route, splits));
        freezeFullSnapshot(List.of(observation), previous, fullDone);
        DataSyncExecutionSummary.StageResult schema = schemaTableStage(schemaDone, state);
        setTableProgress(schema, total, prepared);
        DataSyncExecutionSummary.StageResult full = fullTableStage(observation, fullStatus);
        setTableProgress(full, total, finished);
        DataSyncExecutionSummary.StageResult incremental = incrementalTableStage(observation, streaming, streamStatus);
        List<DataSyncExecutionSummary.StageResult> stages = List.of(schema, full, incremental);
        return report(snapshot, recoveryPoint, stages, List.of(DataSyncExecutionSummary.TableStages.builder()
                .mappingIndex(0).stages(stages).build()));
    }

    private static void setTableProgress(DataSyncExecutionSummary.StageResult stage, Integer total, int completed) {
        boolean done = StageStatus.FINISHED.name().equals(stage.getStatus());
        stage.setProgressUnit("TABLES");
        stage.setPlannedTables(total);
        stage.setCompletedTables(total == null ? completed : done ? total : Math.min(completed, total));
        if (done) {
            stage.setProgressPercent(100);
        } else if (total == null || StageStatus.WAITING.name().equals(stage.getStatus())) {
            stage.setProgressPercent(null);
        } else {
            stage.setProgressPercent((int) Math.min(99L, 100L * completed / total));
        }
    }

    private List<TableObservation> observeTables(
            ExecutionSnapshot snapshot,
            ExecutionState executionState,
            List<TableMetrics> tables,
            List<TableSplitMetrics> splits) {
        List<TableObservation> observations = new ArrayList<>(mappings.size());
        for (int index = 0; index < mappings.size(); index++) {
            TableMapping mapping = mappings.get(index);
            observations.add(new TableObservation(
                    index,
                    executionState == ExecutionState.FINISHED || isSchemaPrepared(mapping, snapshot),
                    aggregateTableMetrics(mapping, tables),
                    aggregateSplitMetrics(mapping, splits)));
        }
        return observations;
    }

    private void advancePhase(
            ExecutionSnapshot snapshot,
            boolean schemaComplete,
            ExecutionState executionState) {
        Phase candidate = Phase.INITIALIZING;
        if (executionState == ExecutionState.FINISHED
                || Boolean.TRUE.equals(snapshot.getStreamReading())) {
            candidate = Phase.STREAMING;
        } else if (schemaComplete && Boolean.TRUE.equals(snapshot.getSnapshotting())) {
            candidate = Phase.SNAPSHOT;
        } else if (schemaComplete
                && phase == Phase.SNAPSHOT
                && Boolean.FALSE.equals(snapshot.getSnapshotting())) {
            candidate = Phase.HANDOFF;
        } else if (schemaComplete
                && (executionState == ExecutionState.FAILED || executionState == ExecutionState.CANCELED)
                && phase == Phase.INITIALIZING) {
            candidate = Phase.SNAPSHOT;
        } else if (schemaComplete
                && snapshot.getSnapshotting() == null
                && snapshot.getSnapshotRecords() != null
                && snapshot.getSnapshotRecords() > 0L) {
            candidate = Phase.SNAPSHOT;
        }
        phase = phase.advanceTo(candidate);
    }

    private void freezeFullSnapshot(
            List<TableObservation> observations,
            Phase previousPhase,
            boolean fullComplete) {
        if (!fullComplete || fullSnapshotFrozen) {
            return;
        }

        // If the first sample already observes streaming, the commit boundary is unknown.
        // Keep incremental committedRows null instead of inventing a baseline.
        if (previousPhase.hasReached(Phase.SNAPSHOT)) {
            for (TableObservation observation : observations) {
                Long committed = observation.metrics() == null
                        ? null
                        : observation.metrics().getCommittedRecords();
                if (committed != null) {
                    fullCommittedRows.put(observation.mappingIndex(), committed);
                }
            }
        }
        fullSnapshotFrozen = true;
    }

    private StageStatuses resolveStatuses(
            boolean schemaComplete,
            boolean fullComplete,
            ExecutionState executionState) {
        StageStatus schemaStatus = schemaComplete
                ? StageStatus.FINISHED
                : terminalStatus(executionState, StageStatus.RUNNING);

        StageStatus fullStatus;
        if (!schemaComplete) {
            fullStatus = StageStatus.WAITING;
        } else if (fullComplete) {
            fullStatus = StageStatus.FINISHED;
        } else if (executionState == ExecutionState.FAILED
                || executionState == ExecutionState.CANCELED) {
            fullStatus = terminalStatus(executionState, StageStatus.WAITING);
        } else {
            fullStatus = phase == Phase.SNAPSHOT ? StageStatus.RUNNING : StageStatus.WAITING;
        }

        StageStatus incrementalStatus;
        if (!fullComplete) {
            incrementalStatus = StageStatus.WAITING;
        } else if (executionState == ExecutionState.FINISHED) {
            incrementalStatus = StageStatus.FINISHED;
        } else if (executionState == ExecutionState.FAILED
                || executionState == ExecutionState.CANCELED) {
            incrementalStatus = terminalStatus(executionState, StageStatus.WAITING);
        } else {
            incrementalStatus = StageStatus.RUNNING;
        }
        return new StageStatuses(schemaStatus, fullStatus, incrementalStatus);
    }

    private boolean isSchemaPrepared(TableMapping mapping, ExecutionSnapshot snapshot) {
        if (Boolean.TRUE.equals(snapshot.getStreamReading())) {
            return true;
        }

        List<String> preparedTables = snapshot.getSchemaPreparedTables() == null
                ? List.of()
                : snapshot.getSchemaPreparedTables();
        if (mapping.isDatabaseScope()) {
            long preparedForDatabase = preparedTables.stream()
                    .filter(mapping::matchesSinkTable)
                    .count();
            Integer sourceTablesTotal = snapshot.getSourceTablesTotal();
            if (sourceTablesTotal != null
                    && sourceTablesTotal > 0
                    && preparedForDatabase >= sourceTablesTotal) {
                return true;
            }
        } else if (preparedTables.stream().anyMatch(mapping::matchesSinkTable)) {
            return true;
        }

        Integer preparedCount = snapshot.getSchemaTablesPrepared();
        int expected = expectedSchemaTableCount(snapshot);
        return preparedCount != null && expected > 0 && preparedCount >= expected;
    }

    private int expectedSchemaTableCount(ExecutionSnapshot snapshot) {
        int explicitTables = (int) mappings.stream()
                .filter(mapping -> !mapping.isDatabaseScope())
                .map(TableMapping::getSinkTable)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .count();
        int databaseTables = 0;
        Integer sourceTablesTotal = snapshot.getSourceTablesTotal();
        if (sourceTablesTotal != null) {
            for (TableMapping mapping : mappings) {
                if (mapping.isDatabaseScope()) {
                    databaseTables += sourceTablesTotal;
                }
            }
        }
        return explicitTables + databaseTables;
    }

    private static TableMetrics aggregateTableMetrics(
            TableMapping mapping,
            List<TableMetrics> tables) {
        List<TableMetrics> matched = tables.stream()
                .filter(table -> table != null
                        && (mapping.matchesSourceTable(table.getSourceTable())
                                || mapping.matchesSinkTable(table.getSinkTable())))
                .toList();
        if (matched.isEmpty()) {
            return null;
        }
        return TableMetrics.builder()
                .sourceTable(mapping.getSourceTable())
                .sinkTable(mapping.getSinkTable())
                .snapshotRecords(sumAvailable(matched, TableMetrics::getSnapshotRecords))
                .incrementalRecords(sumAvailable(matched, TableMetrics::getIncrementalRecords))
                .committedRecords(sumAvailable(matched, TableMetrics::getCommittedRecords))
                .readRecords(sumAvailable(matched, TableMetrics::getReadRecords))
                .build();
    }

    private static SplitProgress aggregateSplitMetrics(
            TableMapping mapping,
            List<TableSplitMetrics> tableSplits) {
        List<TableSplitMetrics> matched = tableSplits.stream()
                .filter(metric -> metric != null
                        && mapping.matchesSourceTable(metric.getTableIdentifier()))
                .toList();
        return new SplitProgress(
                sumAvailable(matched, TableSplitMetrics::getPlannedSplits),
                sumAvailable(matched, TableSplitMetrics::getCompletedSplits));
    }

    private static DataSyncExecutionSummary.StageResult schemaTableStage(
            boolean prepared,
            ExecutionState executionState) {
        StageStatus status = prepared
                ? StageStatus.FINISHED
                : terminalStatus(executionState, StageStatus.RUNNING);
        return DataSyncExecutionSummary.StageResult.builder()
                .step("SCHEMA")
                .status(status.name())
                .progressPercent(prepared ? 100 : 0)
                .progressUnit("TABLES")
                .plannedTables(1)
                .completedTables(prepared ? 1 : 0)
                .failureCode(status == StageStatus.FAILED ? "SCHEMA_PREPARATION_FAILED" : null)
                .action(prepared ? "PREPARED" : null)
                .build();
    }

    private DataSyncExecutionSummary.StageResult fullTableStage(
            TableObservation observation,
            StageStatus status) {
        Long committed = fullCommittedRows.get(observation.mappingIndex());
        if (!fullSnapshotFrozen && committed == null && observation.metrics() != null) {
            committed = observation.metrics().getCommittedRecords();
        }

        return DataSyncExecutionSummary.StageResult.builder()
                .step("FULL")
                .status(status.name())
                .progressPercent(progressPercent(
                        status, observation.splits().planned(), observation.splits().completed()))
                .progressUnit("SPLITS")
                .readRows(observation.metrics() == null
                        ? null
                        : observation.metrics().getSnapshotRecords())
                .committedRows(committed)
                .plannedSplits(observation.splits().planned())
                .completedSplits(observation.splits().completed())
                .build();
    }

    private DataSyncExecutionSummary.StageResult incrementalTableStage(
            TableObservation observation,
            boolean fullComplete,
            StageStatus globalStatus) {
        Long currentCommitted = observation.metrics() == null
                ? null
                : observation.metrics().getCommittedRecords();
        Long snapshotCommitted = fullCommittedRows.get(observation.mappingIndex());
        Long incrementalCommitted = currentCommitted == null || snapshotCommitted == null
                ? null
                : Math.max(0L, currentCommitted - snapshotCommitted);
        StageStatus status = fullComplete ? globalStatus : StageStatus.WAITING;

        return DataSyncExecutionSummary.StageResult.builder()
                .step("INCREMENTAL")
                .status(status.name())
                .progressPercent(status == StageStatus.FINISHED ? 100 : null)
                .progressUnit("RECORDS")
                .readRows(observation.metrics() == null
                        ? null
                        : observation.metrics().getIncrementalRecords())
                .committedRows(incrementalCommitted)
                .build();
    }

    private static DataSyncExecutionSummary.StageResult schemaStage(
            int plannedTables,
            int completedTables,
            StageStatus status) {
        return DataSyncExecutionSummary.StageResult.builder()
                .step("SCHEMA")
                .status(status.name())
                .progressPercent(plannedTables == 0
                        ? 0
                        : (int) (100L * completedTables / plannedTables))
                .progressUnit("TABLES")
                .plannedTables(plannedTables)
                .completedTables(completedTables)
                .failureCode(status == StageStatus.FAILED ? "SCHEMA_PREPARATION_FAILED" : null)
                .build();
    }

    private static DataSyncExecutionSummary.StageResult aggregateFullStage(
            List<DataSyncExecutionSummary.StageResult> tables,
            StageStatus status) {
        Long planned = sumWhenComplete(tables, DataSyncExecutionSummary.StageResult::getPlannedSplits);
        Long completed = sumWhenComplete(tables, DataSyncExecutionSummary.StageResult::getCompletedSplits);
        return DataSyncExecutionSummary.StageResult.builder()
                .step("FULL")
                .status(status.name())
                .progressPercent(progressPercent(status, planned, completed))
                .progressUnit("SPLITS")
                .readRows(sumAvailable(tables, DataSyncExecutionSummary.StageResult::getReadRows))
                .committedRows(sumAvailable(tables, DataSyncExecutionSummary.StageResult::getCommittedRows))
                .plannedSplits(planned)
                .completedSplits(completed)
                .build();
    }

    private static DataSyncExecutionSummary.StageResult aggregateIncrementalStage(
            List<DataSyncExecutionSummary.StageResult> tables,
            StageStatus status) {
        return DataSyncExecutionSummary.StageResult.builder()
                .step("INCREMENTAL")
                .status(status.name())
                .progressPercent(status == StageStatus.FINISHED ? 100 : null)
                .progressUnit("RECORDS")
                .readRows(sumAvailable(tables, DataSyncExecutionSummary.StageResult::getReadRows))
                .committedRows(sumAvailable(tables, DataSyncExecutionSummary.StageResult::getCommittedRows))
                .build();
    }

    private static Integer progressPercent(StageStatus status, Long planned, Long completed) {
        if (status == StageStatus.FINISHED) {
            return 100;
        }
        if (planned == null || completed == null || planned <= 0L) {
            return null;
        }
        return (int) Math.min(99L, Math.max(0L, (completed * 100L) / planned));
    }

    private static Long checkpointId(RecoveryPointSnapshot recoveryPoint) {
        if (recoveryPoint == null || recoveryPoint.getCheckpointId() == null) {
            return null;
        }
        try {
            return Long.valueOf(recoveryPoint.getCheckpointId());
        } catch (NumberFormatException ignored) {
            // Checkpoint ID is optional report metadata; malformed values must not block metrics reporting.
            return null;
        }
    }

    private static StageStatus terminalStatus(ExecutionState state, StageStatus fallback) {
        if (state == ExecutionState.FAILED) {
            return StageStatus.FAILED;
        }
        if (state == ExecutionState.CANCELED) {
            return StageStatus.CANCELED;
        }
        return fallback;
    }

    /**
     * Sums known values while preserving null when no metric was reported.
     */
    private static <T> Long sumAvailable(List<T> values, Function<T, Long> getter) {
        boolean found = false;
        long total = 0L;
        for (T value : values) {
            Long item = getter.apply(value);
            if (item != null) {
                found = true;
                total += item;
            }
        }
        return found ? total : null;
    }

    /**
     * A complete total is only meaningful when every table supplied the metric.
     */
    private static <T> Long sumWhenComplete(List<T> values, Function<T, Long> getter) {
        if (values.isEmpty()) {
            return null;
        }
        long total = 0L;
        for (T value : values) {
            Long item = getter.apply(value);
            if (item == null) {
                return null;
            }
            total += item;
        }
        return total;
    }

    private enum Phase {
        INITIALIZING(0),
        SNAPSHOT(1),
        HANDOFF(2),
        STREAMING(3);

        private final int rank;

        Phase(int rank) {
            this.rank = rank;
        }

        private boolean hasReached(Phase target) {
            return rank >= target.rank;
        }

        private Phase advanceTo(Phase candidate) {
            return candidate.rank > rank ? candidate : this;
        }
    }

    private static final class StageStatuses {

        private final StageStatus schema;
        private final StageStatus full;
        private final StageStatus incremental;

        private StageStatuses(StageStatus schema, StageStatus full, StageStatus incremental) {
            this.schema = schema;
            this.full = full;
            this.incremental = incremental;
        }

        private StageStatus schema() {
            return schema;
        }

        private StageStatus full() {
            return full;
        }

        private StageStatus incremental() {
            return incremental;
        }
    }

    private static final class TableObservation {

        private final int mappingIndex;
        private final boolean schemaPrepared;
        private final TableMetrics metrics;
        private final SplitProgress splits;

        private TableObservation(
                int mappingIndex,
                boolean schemaPrepared,
                TableMetrics metrics,
                SplitProgress splits) {
            this.mappingIndex = mappingIndex;
            this.schemaPrepared = schemaPrepared;
            this.metrics = metrics;
            this.splits = splits;
        }

        private int mappingIndex() {
            return mappingIndex;
        }

        private boolean schemaPrepared() {
            return schemaPrepared;
        }

        private TableMetrics metrics() {
            return metrics;
        }

        private SplitProgress splits() {
            return splits;
        }
    }

    private static final class SplitProgress {

        private final Long planned;
        private final Long completed;

        private SplitProgress(Long planned, Long completed) {
            this.planned = planned;
            this.completed = completed;
        }

        private Long planned() {
            return planned;
        }

        private Long completed() {
            return completed;
        }
    }

}
