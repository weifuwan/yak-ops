package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshotMerger;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionMetricsCollector;
import io.yak.ops.plugin.task.datasync.flink.metrics.FlinkRestMetricsCollector;
import io.yak.ops.plugin.task.datasync.report.ExecutionReporter;
import io.yak.ops.plugin.task.datasync.report.ExecutionSummaryTracker;
import io.yak.ops.plugin.task.datasync.report.ReportPublisher;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.extern.slf4j.Slf4j;

/**
 * Coordinates one DATA_SYNC job lifecycle.
 *
 * <p>A coordinator is single-use. It owns polling, cancellation, reporting and release,
 * while the execution service owns the Flink runtime resources.
 */
@Slf4j
public class ExecutionCoordinator {

    private static final long STATE_POLL_INTERVAL_MILLIS = 1_000L;
    private static final long BATCH_METRICS_POLL_INTERVAL_MILLIS = 1_000L;
    private static final long STREAMING_METRICS_POLL_INTERVAL_MILLIS = 5_000L;
    private static final long FINAL_BATCH_METRICS_SETTLE_MILLIS = 150L;
    private static final long FINAL_BATCH_METRICS_RETRY_INTERVAL_MILLIS = 100L;
    private static final int FINAL_BATCH_METRICS_MAX_ATTEMPTS = 3;
    private static final long SAVEPOINT_READINESS_TIMEOUT_MILLIS = 30_000L;

    private final TaskExecutionContext context;
    private final ExecutionService executionService;
    private final ExecutionMetricsCollector metricsCollector;
    private final ExecutionReporter executionReporter;
    private final AtomicBoolean cancelRequested = new AtomicBoolean();
    private final AtomicBoolean cancelDispatched = new AtomicBoolean();
    private final AtomicBoolean executionStarted = new AtomicBoolean();
    private final AtomicBoolean stopWithSavepointRequested = new AtomicBoolean();

    private volatile ExecutionHandle handle;
    private volatile boolean cancellationConfirmed;
    private volatile ExecutionMode executionMode = ExecutionMode.BATCH;

    public ExecutionCoordinator(TaskExecutionContext context) {
        this(context,
                new MiniClusterExecutionService(),
                new FlinkRestMetricsCollector(),
                new io.yak.ops.plugin.task.datasync.report.RpcReportPublisher(context));
    }

    public ExecutionCoordinator(
            TaskExecutionContext context,
            ExecutionService executionService,
            ExecutionMetricsCollector metricsCollector,
            ReportPublisher reportPublisher) {
        this.context = context;
        this.executionService = java.util.Objects.requireNonNull(executionService, "executionService");
        this.metricsCollector = java.util.Objects.requireNonNull(metricsCollector, "metricsCollector");
        this.executionReporter = new ExecutionReporter(
                java.util.Objects.requireNonNull(reportPublisher, "reportPublisher"));
    }

    /**
     * Executes one pipeline with its complete runtime configuration.
     *
     * <p>Keeping one entry point avoids ambiguous null overloads and prevents the
     * boolean realtime flag from duplicating ExecutionMode.
     */
    public void execute(
            FlinkPipelineExecution execution,
            List<TableMapping> tableMappings,
            String restorePath,
            String recoveredFromRecoveryPointId,
            ExecutionMode executionMode) throws Exception {
        if (executionMode == null) {
            throw new IllegalArgumentException("DATA_SYNC execution mode is required");
        }
        if (!executionMode.isStreaming()
                && ((restorePath != null && !restorePath.trim().isEmpty())
                        || (recoveredFromRecoveryPointId != null
                                && !recoveredFromRecoveryPointId.trim().isEmpty()))) {
            throw new IllegalArgumentException(
                    "Flink restore paths are only supported for STREAMING DATA_SYNC executions");
        }
        if (!executionStarted.compareAndSet(false, true)) {
            throw new IllegalStateException("DATA_SYNC execution coordinator can only be executed once");
        }

        this.executionMode = executionMode;
        if (cancelRequested.get()) {
            cancellationConfirmed = true;
            return;
        }

        String executionId = UUID.randomUUID().toString();
        ExecutionSnapshot latestSnapshot = null;
        RecoveryPointSnapshot latestRecoveryPoint = null;
        long sequence = 0L;
        long nextMetricsTime = 0L;

        try {
            handle = executionService.submit(
                    execution, executionId, context.getTaskInstanceId(), restorePath);
            if (handle == null) {
                throw new IllegalStateException("DATA_SYNC execution service returned an empty execution handle");
            }
            handle.setTableMappings(tableMappings);

            boolean realtime = executionMode.isStreaming();
            ExecutionSummaryTracker summaryTracker = realtime
                    && !handle.getTableMappings().isEmpty()
                    ? new ExecutionSummaryTracker(
                            handle.getTableMappings(), restorePath != null && !restorePath.trim().isEmpty())
                    : null;

            if (cancelRequested.get()) {
                dispatchCancellation();
            }

            while (true) {
                ExecutionState state = executionService.queryState(handle);
                if (state == null) {
                    throw new IllegalStateException(
                            "Flink returned an empty execution state, jobId=" + handle.getJobId());
                }

                long now = System.currentTimeMillis();
                if (state.isTerminal()) {
                    // Give the asynchronous REST metric cache a bounded finalization window before
                    // releasing the MiniCluster. Publish only FINAL, not a terminal SNAPSHOT.
                    latestSnapshot = realtime
                            ? collectOrReuse(handle, latestSnapshot, false)
                            : collectFinalBatchSnapshot(handle, latestSnapshot);
                    if (realtime) {
                        latestRecoveryPoint = collectLatestCheckpointOrReuse(handle, latestRecoveryPoint);
                    }
                    executionReporter.publish(
                            handle,
                            ++sequence,
                            "FINAL",
                            executionMode,
                            state,
                            latestSnapshot,
                            latestRecoveryPoint,
                            recoveredFromRecoveryPointId,
                            summaryTracker);

                    if (state == ExecutionState.CANCELED) {
                        if (cancelRequested.get()) {
                            cancellationConfirmed = true;
                            return;
                        }
                        throw new IllegalStateException(
                                "Flink CDC job was canceled without a Yak Ops cancellation request: "
                                        + handle.getJobId());
                    }
                    if (state == ExecutionState.FAILED) {
                        throw new IllegalStateException("Flink CDC job failed: " + handle.getJobId());
                    }
                    return;
                }

                if (latestSnapshot == null || now >= nextMetricsTime) {
                    latestSnapshot = collectOrReuse(handle, latestSnapshot, !realtime);
                    if (realtime) {
                        latestRecoveryPoint = collectLatestCheckpointOrReuse(handle, latestRecoveryPoint);
                    }
                    executionReporter.publish(
                            handle,
                            ++sequence,
                            "SNAPSHOT",
                            executionMode,
                            state,
                            latestSnapshot,
                            latestRecoveryPoint,
                            recoveredFromRecoveryPointId,
                            summaryTracker);
                    nextMetricsTime = now + (realtime
                            ? STREAMING_METRICS_POLL_INTERVAL_MILLIS
                            : BATCH_METRICS_POLL_INTERVAL_MILLIS);
                }

                if (cancelRequested.get()) {
                    dispatchCancellation();
                }
                Thread.sleep(STATE_POLL_INTERVAL_MILLIS);
            }
        } finally {
            releaseExecution();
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
            // Cancellation before execute() means no Flink job will be submitted.
            cancellationConfirmed = true;
        }
    }

    public String triggerSavepoint() throws Exception {
        ExecutionHandle current = requireStreamingExecution("Savepoint");
        return executionService.triggerSavepoint(current);
    }

    public String stopWithSavepoint() throws Exception {
        ExecutionHandle current = requireStreamingExecution("Stop with Savepoint");
        if (!stopWithSavepointRequested.compareAndSet(false, true)) {
            throw new IllegalStateException("CDC stop with savepoint is already in progress");
        }
        try {
            waitForSavepointReadiness(current);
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

    private ExecutionHandle requireStreamingExecution(String operation) {
        ExecutionHandle current = handle;
        if (current == null) {
            throw new IllegalStateException("CDC execution is not active");
        }
        if (!executionMode.isStreaming()) {
            throw new IllegalStateException(
                    operation + " is only supported for STREAMING DATA_SYNC executions");
        }
        return current;
    }

    private void waitForSavepointReadiness(ExecutionHandle current) throws Exception {
        long deadline = System.nanoTime()
                + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(SAVEPOINT_READINESS_TIMEOUT_MILLIS);
        while (true) {
            boolean ready;
            try {
                ready = executionService.areAllTasksRunning(current);
            } catch (java.io.IOException exception) {
                if (System.nanoTime() >= deadline) {
                    throw new IllegalStateException(
                            "Could not verify Flink task readiness within 30 seconds; no Savepoint was created",
                            exception);
                }
                Thread.sleep(STATE_POLL_INTERVAL_MILLIS);
                continue;
            }
            if (ready) {
                return;
            }

            ExecutionState state = executionService.queryState(current);
            if (state == null || state.isTerminal()) {
                throw new IllegalStateException(
                        "Cannot create Savepoint because the Flink job is not running (state=" + state + ")");
            }
            if (System.nanoTime() >= deadline) {
                throw new IllegalStateException(
                        "Flink tasks did not all reach RUNNING within 30 seconds; no Savepoint was created");
            }
            Thread.sleep(STATE_POLL_INTERVAL_MILLIS);
        }
    }

    private void dispatchCancellation() throws Exception {
        ExecutionHandle current = handle;
        if (current != null && cancelDispatched.compareAndSet(false, true)) {
            try {
                executionService.cancel(current);
            } catch (Exception exception) {
                cancelDispatched.set(false);
                throw exception;
            }
        }
    }

    private RecoveryPointSnapshot collectLatestCheckpointOrReuse(
            ExecutionHandle current,
            RecoveryPointSnapshot previous) throws InterruptedException {
        try {
            RecoveryPointSnapshot latest = executionService.getLatestCompletedCheckpoint(current);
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
            log.warn("Failed to collect latest Flink checkpoint, taskInstanceId={}, executionId={}, jobId={}",
                    current.getTaskInstanceId(), current.getExecutionId(), current.getJobId(), exception);
            return previous;
        }
    }

    private ExecutionSnapshot collectFinalBatchSnapshot(
            ExecutionHandle current,
            ExecutionSnapshot previous) throws InterruptedException {
        // The REST API serves the JobManager's asynchronously refreshed metric cache.
        // Allow at least one refresh after the terminal transition before sampling.
        Thread.sleep(FINAL_BATCH_METRICS_SETTLE_MILLIS);

        ExecutionSnapshot latest = previous;
        for (int attempt = 1; attempt <= FINAL_BATCH_METRICS_MAX_ATTEMPTS; attempt++) {
            log.info(
                    "Final batch metrics collection started, taskInstanceId={}, executionId={}, jobId={}, attempt={}/{}",
                    current.getTaskInstanceId(),
                    current.getExecutionId(),
                    current.getJobId(),
                    attempt,
                    FINAL_BATCH_METRICS_MAX_ATTEMPTS);
            latest = collectOrReuse(current, latest, true);
            log.info(
                    "Final batch metrics collection completed, taskInstanceId={}, executionId={}, jobId={}, attempt={}, metricsState={}, readRecords={}, snapshotRecords={}, incrementalRecords={}, committedRecords={}, tables={}",
                    current.getTaskInstanceId(),
                    current.getExecutionId(),
                    current.getJobId(),
                    attempt,
                    latest == null ? null : latest.getMetricsState(),
                    latest == null ? null : latest.getReadRecords(),
                    latest == null ? null : latest.getSnapshotRecords(),
                    latest == null ? null : latest.getIncrementalRecords(),
                    latest == null ? null : latest.getCommittedRecords(),
                    latest == null ? null : latest.getTables());
            if (attempt >= 2 && latest != null && "AVAILABLE".equals(latest.getMetricsState())) {
                log.info(
                        "Collected final batch metrics, taskInstanceId={}, executionId={}, jobId={}, attempts={}, readRecords={}, committedRecords={}",
                        current.getTaskInstanceId(),
                        current.getExecutionId(),
                        current.getJobId(),
                        attempt,
                        latest.getReadRecords(),
                        latest.getCommittedRecords());
                return latest;
            }
            if (attempt < FINAL_BATCH_METRICS_MAX_ATTEMPTS) {
                Thread.sleep(FINAL_BATCH_METRICS_RETRY_INTERVAL_MILLIS);
            }
        }

        log.warn(
                "Final batch metrics remain incomplete, taskInstanceId={}, executionId={}, jobId={}, metricsState={}, readRecords={}, committedRecords={}",
                current.getTaskInstanceId(),
                current.getExecutionId(),
                current.getJobId(),
                latest == null ? null : latest.getMetricsState(),
                latest == null ? null : latest.getReadRecords(),
                latest == null ? null : latest.getCommittedRecords());
        return latest;
    }

    private ExecutionSnapshot collectOrReuse(
            ExecutionHandle current,
            ExecutionSnapshot previous,
            boolean preserveBatchMetrics) throws InterruptedException {
        try {
            ExecutionSnapshot collected = metricsCollector.collect(current);
            if (collected == null) {
                throw new IllegalStateException("Metrics collector returned a null snapshot");
            }
            if (previous != null && "UNAVAILABLE".equals(collected.getMetricsState())) {
                return previous.toBuilder()
                        .metricsState("STALE")
                        .errorMessage(collected.getErrorMessage())
                        .build();
            }
            return previous != null && preserveBatchMetrics
                    ? ExecutionSnapshotMerger.mergeBatchMetrics(collected, previous)
                    : collected;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw exception;
        } catch (Exception exception) {
            log.warn("Failed to collect Flink CDC metrics, taskInstanceId={}, executionId={}, jobId={}",
                    current.getTaskInstanceId(), current.getExecutionId(), current.getJobId(), exception);
            if (previous != null) {
                return previous.toBuilder()
                        .metricsState("STALE")
                        .errorMessage(exception.getMessage())
                        .build();
            }
            return ExecutionSnapshot.builder()
                    .metricsState("UNAVAILABLE")
                    .errorMessage(exception.getMessage())
                    .collectedAt(System.currentTimeMillis())
                    .build();
        }
    }


    private void releaseExecution() {
        ExecutionHandle current = handle;
        if (current == null) {
            return;
        }
        try {
            executionService.release(current);
        } catch (Exception firstFailure) {
            if (firstFailure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while releasing CDC execution, taskInstanceId={}, executionId={}, jobId={}",
                        current.getTaskInstanceId(), current.getExecutionId(), current.getJobId(), firstFailure);
                return;
            }
            try {
                // release() is required to be idempotent and retryable after a partial failure.
                executionService.release(current);
                log.warn("CDC execution resources were released on retry, taskInstanceId={}, executionId={}, jobId={}",
                        current.getTaskInstanceId(), current.getExecutionId(), current.getJobId(), firstFailure);
            } catch (Exception retryFailure) {
                firstFailure.addSuppressed(retryFailure);
                log.error("Failed to release CDC execution after retry, taskInstanceId={}, executionId={}, jobId={}",
                        current.getTaskInstanceId(), current.getExecutionId(), current.getJobId(), firstFailure);
            }
        } finally {
            handle = null;
        }
    }
}
