package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.api.TaskExecutionContext;
import io.yak.ops.plugin.task.datasync.pipeline.TableMapping;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionMetricsCollector;
import io.yak.ops.plugin.task.datasync.flink.metrics.FlinkRestMetricsCollector;
import io.yak.ops.plugin.task.datasync.report.ExecutionReporter;
import io.yak.ops.plugin.task.datasync.report.ReportPublisher;

import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ExecutionCoordinator {

    private static final long STATE_POLL_INTERVAL_MILLIS = 1_000L;
    private static final long METRICS_POLL_INTERVAL_MILLIS = 5_000L;

    private final TaskExecutionContext context;
    private final ExecutionService executionService;
    private final ExecutionMetricsCollector metricsCollector;
    private final ExecutionReporter executionReporter;
    private final AtomicBoolean cancelRequested = new AtomicBoolean();
    private final AtomicBoolean cancelDispatched = new AtomicBoolean();
    private final AtomicBoolean executionStarted = new AtomicBoolean();

    private volatile ExecutionHandle handle;
    private volatile ExecutionService activeExecutionService;
    private volatile boolean cancellationConfirmed;
    private volatile ExecutionMode executionMode = ExecutionMode.BATCH;
    private final AtomicBoolean stopWithSavepointRequested = new AtomicBoolean();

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
        this.executionReporter = new ExecutionReporter(reportPublisher);
    }

    public void execute(FlinkPipelineExecution execution) throws Exception {
        execute(execution, Collections.emptyList(), null, null, false);
    }

    public void execute(
                        FlinkPipelineExecution execution, List<TableMapping> tableMappings) throws Exception {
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
                        List<TableMapping> tableMappings,
                        String restorePath,
                        String recoveredFromRecoveryPointId) throws Exception {
        execute(execution, tableMappings, restorePath, recoveredFromRecoveryPointId, false);
    }

    public void execute(
            FlinkPipelineExecution execution,
            List<TableMapping> tableMappings,
            String restorePath,
            String recoveredFromRecoveryPointId,
            boolean realtime) throws Exception {
        execute(
                execution,
                tableMappings,
                restorePath,
                recoveredFromRecoveryPointId,
                realtime ? ExecutionMode.STREAMING : ExecutionMode.BATCH);
    }

    public void execute(
            FlinkPipelineExecution execution,
            List<TableMapping> tableMappings,
            String restorePath,
            String recoveredFromRecoveryPointId,
            ExecutionMode executionMode) throws Exception {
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
        ExecutionSnapshot latestSnapshot = null;
        RecoveryPointSnapshot latestRecoveryPoint = null;
        long sequence = 0L;
        long nextMetricsTime = 0L;
        ExecutionState finalState = ExecutionState.CREATED;
        ExecutionService currentExecutionService = executionService;
        activeExecutionService = currentExecutionService;
        try {
            handle = currentExecutionService.submit(execution, executionId, context.getTaskInstanceId(), restorePath);
            handle.setTableMappings(tableMappings == null
                    ? Collections.emptyList()
                    : new ArrayList<>(tableMappings));
            ExecutionSummaryTracker summaryTracker = realtime
                    && handle.getTableMappings() != null
                    && !handle.getTableMappings().isEmpty()
                    ? new ExecutionSummaryTracker(
                            handle.getTableMappings(), restorePath != null && !restorePath.trim().isEmpty())
                    : null;
            if (cancelRequested.get()) {
                dispatchCancellation();
            }

            while (true) {
                finalState = currentExecutionService.queryState(handle);
                long now = System.currentTimeMillis();
                if (latestSnapshot == null || now >= nextMetricsTime || finalState.isTerminal()) {
                    latestSnapshot = collectOrReuse(handle, latestSnapshot);
                    if (realtime) {
                        latestRecoveryPoint = collectLatestCheckpointOrReuse(
                                currentExecutionService, handle, latestRecoveryPoint);
                    }
                    executionReporter.publish(handle, ++sequence, "SNAPSHOT", executionMode, finalState, latestSnapshot,
                            latestRecoveryPoint, recoveredFromRecoveryPointId, summaryTracker);
                    nextMetricsTime = now + METRICS_POLL_INTERVAL_MILLIS;
                }

                if (finalState.isTerminal()) {
                    ExecutionSnapshot finalSnapshot = collectOrReuse(handle, latestSnapshot);
                    if (realtime) {
                        latestRecoveryPoint = collectLatestCheckpointOrReuse(
                                executionService, handle, latestRecoveryPoint);
                    }
                    executionReporter.publish(handle, ++sequence, "FINAL", executionMode, finalState, finalSnapshot,
                            latestRecoveryPoint, recoveredFromRecoveryPointId, summaryTracker);
                    if (finalState == ExecutionState.CANCELED) {
                        cancellationConfirmed = true;
                    }
                    if (finalState == ExecutionState.FAILED) {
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
            ExecutionHandle current = handle;
            if (current != null) {
                try {
                    currentExecutionService.release(current);
                } catch (Exception exception) {
                    log.warn("Failed to release CDC execution, taskInstanceId={}, executionId={}, jobId={}",
                            current.getTaskInstanceId(), current.getExecutionId(), current.getJobId(), exception);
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
        ExecutionHandle current = handle;
        ExecutionService executionService = activeExecutionService;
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
        ExecutionHandle current = handle;
        ExecutionService executionService = activeExecutionService;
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
        ExecutionHandle current = handle;
        ExecutionService executionService = activeExecutionService;
        if (current != null && executionService != null && cancelDispatched.compareAndSet(false, true)) {
            try {
                executionService.cancel(current);
            } catch (Exception exception) {
                cancelDispatched.set(false);
                throw exception;
            }
        }
    }

    private RecoveryPointSnapshot collectLatestCheckpointOrReuse(
                                                                         ExecutionService executionService,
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

    private ExecutionSnapshot collectOrReuse(
            ExecutionHandle current,
            ExecutionSnapshot previous) throws InterruptedException {
        try {
            ExecutionSnapshot collected = metricsCollector.collect(current);
            if (collected == null) {
                throw new IllegalStateException("Metrics collector returned a null snapshot");
            }
            if (previous != null && "UNAVAILABLE".equals(collected.getMetricsState())) {
                // Keep the last successful sample timestamp when the current poll has no metrics.
                return previous.toBuilder()
                        .metricsState("STALE")
                        .errorMessage(collected.getErrorMessage())
                        .build();
            }
            return collected;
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

}