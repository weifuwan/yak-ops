package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.extract.master.transportor.DataSyncExecutionMetrics;
import io.yak.ops.extract.master.transportor.DataSyncBatchReport;
import io.yak.ops.extract.master.transportor.DataSyncExecutionSummary;
import io.yak.ops.extract.master.transportor.DataSyncRecoveryPointReport;
import io.yak.ops.extract.master.transportor.DataSyncReportAck;
import io.yak.ops.extract.master.transportor.DataSyncReportRequest;
import io.yak.ops.extract.master.transportor.DataSyncTableMetrics;
import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.DataSyncTableMapping;
import io.yak.ops.plugin.task.datasync.metrics.DataSyncExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.DataSyncMetricsService;
import io.yak.ops.plugin.task.datasync.report.DataSyncExecutionSummaryTracker;
import io.yak.ops.plugin.task.datasync.report.DataSyncBatchReportBuilder;
import io.yak.ops.plugin.task.datasync.report.DataSyncReportPublisher;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.extern.slf4j.Slf4j;

/** Coordinates CDC execution, metrics collection and report delivery without changing Workflow. */
@Slf4j
public class DataSyncExecutionCoordinator {

    private static final long STATE_POLL_INTERVAL_MILLIS = 1_000L;
    private static final long METRICS_POLL_INTERVAL_MILLIS = 5_000L;

    private final TaskExecutionContext context;
    private final DataSyncExecutionServiceFactory executionServiceFactory;
    private final DataSyncMetricsService metricsService;
    private final DataSyncReportPublisher reportPublisher;
    private final DataSyncBatchReportBuilder batchReportBuilder = new DataSyncBatchReportBuilder();
    private final AtomicBoolean cancelRequested = new AtomicBoolean();
    private final AtomicBoolean cancelDispatched = new AtomicBoolean();
    private final AtomicBoolean executionStarted = new AtomicBoolean();

    private volatile DataSyncExecutionHandle handle;
    private volatile DataSyncExecutionService activeExecutionService;
    private volatile boolean cancellationConfirmed;
    private volatile DataSyncExecutionMode executionMode = DataSyncExecutionMode.BATCH;
    private final AtomicBoolean stopWithSavepointRequested = new AtomicBoolean();

    public DataSyncExecutionCoordinator(TaskExecutionContext context) {
        this(context,
                new MiniClusterDataSyncExecutionServiceFactory(),
                new io.yak.ops.plugin.task.datasync.metrics.FlinkRestDataSyncMetricsService(),
                new io.yak.ops.plugin.task.datasync.report.RpcDataSyncReportPublisher(context));
    }

    public DataSyncExecutionCoordinator(
                                        TaskExecutionContext context,
                                        DataSyncExecutionService executionService,
                                        DataSyncMetricsService metricsService,
                                        DataSyncReportPublisher reportPublisher) {
        this(context, () -> executionService, metricsService, reportPublisher);
    }

    public DataSyncExecutionCoordinator(
                                        TaskExecutionContext context,
                                        DataSyncExecutionServiceFactory executionServiceFactory,
                                        DataSyncMetricsService metricsService,
                                        DataSyncReportPublisher reportPublisher) {
        this.context = context;
        this.executionServiceFactory = executionServiceFactory;
        this.metricsService = metricsService;
        this.reportPublisher = reportPublisher;
    }

    public void execute(FlinkPipelineExecution execution) throws Exception {
        execute(execution, Collections.emptyList(), null, null, false);
    }

    public void execute(
                        FlinkPipelineExecution execution, List<DataSyncTableMapping> tableMappings) throws Exception {
        execute(execution, tableMappings, null, null, false);
    }

    public void execute(FlinkPipelineExecution execution, String restorePath) throws Exception {
        execute(execution, Collections.emptyList(), restorePath, null, false);
    }

    public void execute(
                        FlinkPipelineExecution execution, String restorePath, String recoveredFromRecoveryPointId)
            throws Exception {
        execute(execution, Collections.emptyList(), restorePath, recoveredFromRecoveryPointId, false);
    }

    public void execute(
                        FlinkPipelineExecution execution,
                        List<DataSyncTableMapping> tableMappings,
                        String restorePath,
                        String recoveredFromRecoveryPointId) throws Exception {
        execute(execution, tableMappings, restorePath, recoveredFromRecoveryPointId, false);
    }

    public void execute(
            FlinkPipelineExecution execution,
            List<DataSyncTableMapping> tableMappings,
            String restorePath,
            String recoveredFromRecoveryPointId,
            boolean realtime) throws Exception {
        execute(
                execution,
                tableMappings,
                restorePath,
                recoveredFromRecoveryPointId,
                realtime ? DataSyncExecutionMode.STREAMING : DataSyncExecutionMode.BATCH);
    }

    public void execute(
            FlinkPipelineExecution execution,
            List<DataSyncTableMapping> tableMappings,
            String restorePath,
            String recoveredFromRecoveryPointId,
            DataSyncExecutionMode executionMode) throws Exception {
        if (executionMode == null) {
            throw new IllegalArgumentException("DATA_SYNC execution mode is required");
        }
        this.executionMode = executionMode;
        boolean realtime = executionMode.isStreaming();
        if (cancelRequested.get()) {
            cancellationConfirmed = true;
            return;
        }

        executionStarted.set(true);
        if (cancelRequested.get()) {
            cancellationConfirmed = true;
            return;
        }
        String executionId = UUID.randomUUID().toString();
        DataSyncExecutionSnapshot latestSnapshot = null;
        DataSyncRecoveryPointSnapshot latestRecoveryPoint = null;
        long sequence = 0L;
        long nextMetricsTime = 0L;
        DataSyncExecutionState finalState = DataSyncExecutionState.CREATED;
        DataSyncExecutionService executionService = executionServiceFactory.create();
        if (executionService == null) {
            throw new IllegalStateException("DataSync execution service factory returned null");
        }
        activeExecutionService = executionService;
        try {
            handle = executionService.submit(execution, executionId, context.getTaskInstanceId(), restorePath);
            handle.setTableMappings(tableMappings == null
                    ? Collections.emptyList()
                    : new ArrayList<>(tableMappings));
            DataSyncExecutionSummaryTracker summaryTracker = realtime
                    && handle.getTableMappings() != null
                    && !handle.getTableMappings().isEmpty()
                    ? new DataSyncExecutionSummaryTracker(
                            handle.getTableMappings(), restorePath != null && !restorePath.trim().isEmpty())
                    : null;
            if (cancelRequested.get()) {
                dispatchCancellation();
            }

            while (true) {
                finalState = executionService.queryState(handle);
                long now = System.currentTimeMillis();
                if (latestSnapshot == null || now >= nextMetricsTime || finalState.isTerminal()) {
                    latestSnapshot = collectOrReuse(handle, latestSnapshot);
                    if (realtime) {
                        latestRecoveryPoint = collectLatestCheckpointOrReuse(
                                executionService, handle, latestRecoveryPoint);
                    }
                    publish(handle, ++sequence, "SNAPSHOT", finalState, latestSnapshot,
                            latestRecoveryPoint, recoveredFromRecoveryPointId, summaryTracker);
                    nextMetricsTime = now + METRICS_POLL_INTERVAL_MILLIS;
                }

                if (finalState.isTerminal()) {
                    DataSyncExecutionSnapshot finalSnapshot = collectOrReuse(handle, latestSnapshot);
                    if (realtime) {
                        latestRecoveryPoint = collectLatestCheckpointOrReuse(
                                executionService, handle, latestRecoveryPoint);
                    }
                    publish(handle, ++sequence, "FINAL", finalState, finalSnapshot,
                            latestRecoveryPoint, recoveredFromRecoveryPointId, summaryTracker);
                    if (finalState == DataSyncExecutionState.CANCELED) {
                        cancellationConfirmed = true;
                    }
                    if (finalState == DataSyncExecutionState.FAILED) {
                        throw new IllegalStateException(
                                "Flink CDC job failed: " + handle.getJobId());
                    }
                    return;
                }

                if (cancelRequested.get()) {
                    dispatchCancellation();
                }
                Thread.sleep(STATE_POLL_INTERVAL_MILLIS);
            }
        } finally {
            DataSyncExecutionHandle current = handle;
            if (current != null) {
                try {
                    executionService.release(current);
                } catch (Exception exception) {
                    log.warn("Failed to release CDC execution, executionId={}", current.getExecutionId(), exception);
                } finally {
                    handle = null;
                    activeExecutionService = null;
                }
            } else {
                activeExecutionService = null;
            }
        }
    }

    public void cancel() throws InterruptedException, ExecutionException {
        cancelRequested.set(true);
        if (handle != null) {
            try {
                dispatchCancellation();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw exception;
            } catch (Exception exception) {
                throw new ExecutionException(exception);
            }
        } else if (!executionStarted.get()) {
            cancellationConfirmed = true;
        }
    }

    public String triggerSavepoint() throws Exception {
        if (!executionMode.isStreaming()) {
            throw new IllegalStateException("Savepoint is only supported for STREAMING DATA_SYNC executions");
        }
        DataSyncExecutionHandle current = handle;
        DataSyncExecutionService executionService = activeExecutionService;
        if (current == null || executionService == null) {
            throw new IllegalStateException("CDC execution is not active");
        }
        return executionService.triggerSavepoint(current);
    }

    public String stopWithSavepoint() throws Exception {
        if (!executionMode.isStreaming()) {
            throw new IllegalStateException("Stop with Savepoint is only supported for STREAMING DATA_SYNC executions");
        }
        if (!stopWithSavepointRequested.compareAndSet(false, true)) {
            throw new IllegalStateException("CDC stop with savepoint is already in progress");
        }
        DataSyncExecutionHandle current = handle;
        DataSyncExecutionService executionService = activeExecutionService;
        if (current == null || executionService == null) {
            stopWithSavepointRequested.set(false);
            throw new IllegalStateException("CDC execution is not active");
        }
        try {
            String restorePath = executionService.stopWithSavepoint(current);
            if (restorePath == null || restorePath.trim().isEmpty()) {
                throw new IllegalStateException("Flink did not return a savepoint path");
            }
            cancellationConfirmed = true;
            cancelDispatched.set(true);
            cancelRequested.set(true);
            return restorePath;
        } catch (Exception exception) {
            stopWithSavepointRequested.set(false);
            throw exception;
        }
    }

    public boolean isCancelRequested() {
        return cancelRequested.get();
    }

    public boolean isCancellationConfirmed() {
        return cancellationConfirmed;
    }

    private void dispatchCancellation() throws Exception {
        DataSyncExecutionHandle current = handle;
        DataSyncExecutionService executionService = activeExecutionService;
        if (current != null && executionService != null && cancelDispatched.compareAndSet(false, true)) {
            try {
                executionService.cancel(current);
            } catch (Exception exception) {
                cancelDispatched.set(false);
                throw exception;
            }
        }
    }

    private DataSyncRecoveryPointSnapshot collectLatestCheckpointOrReuse(
                                                                         DataSyncExecutionService executionService,
                                                                         DataSyncExecutionHandle current,
                                                                         DataSyncRecoveryPointSnapshot previous) throws InterruptedException {
        try {
            DataSyncRecoveryPointSnapshot latest = executionService.getLatestCompletedCheckpoint(current);
            if (latest == null) {
                return previous;
            }
            if (previous == null
                    || !java.util.Objects.equals(previous.getRecoveryPointId(), latest.getRecoveryPointId())) {
                return latest;
            }
            return latest.getCompletedAt() >= previous.getCompletedAt() ? latest : previous;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (Exception exception) {
            log.warn("Failed to collect latest Flink checkpoint, executionId={}",
                    current.getExecutionId(), exception);
            return previous;
        }
    }

    private DataSyncExecutionSnapshot collectOrReuse(
                                                     DataSyncExecutionHandle current,
                                                     DataSyncExecutionSnapshot previous) {
        try {
            DataSyncExecutionSnapshot collected = metricsService.collect(current);
            if (collected == null) {
                throw new IllegalStateException("Metrics service returned an empty snapshot");
            }
            if (previous == null) {
                return collected;
            }
            if ("UNAVAILABLE".equals(collected.getMetricsState())) {
                // Keep the timestamp of the last successful sample; a failed poll must not
                // make old counters look freshly collected.
                return previous.toBuilder()
                        .metricsState("STALE")
                        .errorMessage(collected.getErrorMessage())
                        .build();
            }
            // A partial response is still a point-in-time snapshot. Do not fill missing
            // counters or tables with values from an older sample.
            return collected;
        } catch (Exception exception) {
            log.warn("Failed to collect Flink CDC metrics, executionId={}",
                    current.getExecutionId(), exception);
            if (previous != null) {
                return previous.toBuilder()
                        .metricsState("STALE")
                        .errorMessage(exception.getMessage())
                        .build();
            }
            return DataSyncExecutionSnapshot.builder()
                    .metricsState("UNAVAILABLE")
                    .errorMessage(exception.getMessage())
                    .collectedAt(System.currentTimeMillis())
                    .build();
        }
    }

    private void publish(
                         DataSyncExecutionHandle current,
                         long sequence,
                         String reportType,
                         DataSyncExecutionState state,
                         DataSyncExecutionSnapshot snapshot,
                         DataSyncRecoveryPointSnapshot recoveryPoint,
                         String recoveredFromRecoveryPointId,
                         DataSyncExecutionSummaryTracker summaryTracker) {
        DataSyncExecutionSummary executionSummary = null;
        if (summaryTracker != null) {
            try {
                executionSummary = summaryTracker.update(snapshot, state, recoveryPoint);
            } catch (RuntimeException exception) {
                log.warn("Failed to build CDC execution stage summary, executionId={}",
                        current.getExecutionId(), exception);
            }
        }
        DataSyncBatchReport batchReport = executionMode.isStreaming()
                ? null
                : batchReportBuilder.build(current.getTableMappings(), snapshot, state);
        DataSyncExecutionMetrics summary = DataSyncExecutionMetrics.builder()
                .readRecords(snapshot.getReadRecords())
                .snapshotRecords(snapshot.getSnapshotRecords())
                .incrementalRecords(snapshot.getIncrementalRecords())
                .insertRecords(snapshot.getInsertRecords())
                .updateRecords(snapshot.getUpdateRecords())
                .deleteRecords(snapshot.getDeleteRecords())
                .committedRecords(snapshot.getCommittedRecords())
                .ddlEvents(snapshot.getDdlEvents())
                .errorRecords(snapshot.getErrorRecords())
                .executionSummary(executionSummary)
                .batchReport(batchReport)
                .build();

        java.util.List<DataSyncTableMetrics> tables = snapshot.getTables().stream()
                .map(table -> DataSyncTableMetrics.builder()
                        .sourceTable(table.getSourceTable())
                        .sinkTable(table.getSinkTable())
                        .metricsState("STALE".equals(snapshot.getMetricsState())
                                ? "STALE"
                                : (table.getMetricsState() == null
                                        ? snapshot.getMetricsState()
                                        : table.getMetricsState()))
                        .readRecords(table.getReadRecords())
                        .snapshotRecords(table.getSnapshotRecords())
                        .incrementalRecords(table.getIncrementalRecords())
                        .insertRecords(table.getInsertRecords())
                        .updateRecords(table.getUpdateRecords())
                        .deleteRecords(table.getDeleteRecords())
                        .committedRecords(table.getCommittedRecords())
                        .ddlEvents(table.getDdlEvents())
                        .build())
                .collect(java.util.stream.Collectors.toList());

        DataSyncReportRequest request = DataSyncReportRequest.builder()
                .protocolVersion(1)
                .executionId(current.getExecutionId())
                .taskInstanceId(current.getTaskInstanceId())
                .jobId(current.getJobId())
                .deploymentMode(current.getDeploymentMode())
                .clusterId(current.getClusterId())
                .sequence(sequence)
                .submittedAt(current.getSubmittedAt())
                .reportType(reportType)
                .executionState(state.name())
                .metricsState(snapshot.getMetricsState())
                .collectedAt(snapshot.getCollectedAt())
                .metricsError(snapshot.getErrorMessage())
                .summary(summary)
                .tables(tables)
                .offsets("STALE".equals(snapshot.getMetricsState())
                        || "UNAVAILABLE".equals(snapshot.getMetricsState())
                        ? Collections.emptyList() : snapshot.getSourceOffsets())
                .recoveryPoint(recoveryPoint == null ? null : DataSyncRecoveryPointReport.builder()
                        .recoveryPointId(recoveryPoint.getRecoveryPointId())
                        .checkpointId(recoveryPoint.getCheckpointId())
                        .recoveryType(recoveryPoint.getRecoveryType())
                        .restorePath(recoveryPoint.getRestorePath())
                        .completedAt(recoveryPoint.getCompletedAt())
                        .build())
                .recoveredFromRecoveryPointId(recoveredFromRecoveryPointId)
                .build();
        try {
            DataSyncReportAck ack = reportPublisher.publish(request);
            if (ack == null) {
                log.warn("Master returned an empty CDC report acknowledgement, executionId={}, sequence={}",
                        current.getExecutionId(), sequence);
            } else if (!ack.isAccepted()) {
                log.warn("Master rejected CDC report, executionId={}, sequence={}, result={}, message={}",
                        current.getExecutionId(), sequence, ack.getResult(), ack.getMessage());
            }
        } catch (Exception exception) {
            log.warn("Failed to publish CDC metrics, executionId={}, sequence={}, type={}",
                    current.getExecutionId(), sequence, reportType, exception);
        }
    }
}
