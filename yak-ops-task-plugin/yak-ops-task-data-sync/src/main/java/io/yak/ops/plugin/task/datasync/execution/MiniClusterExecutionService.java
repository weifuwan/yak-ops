package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.common.logging.TaskLogContext;
import io.yak.ops.common.logging.TaskLogRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;

import org.apache.flink.api.common.JobID;
import org.apache.flink.api.common.JobStatus;
import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;
import org.apache.flink.cdc.composer.utils.ConnectorClassLoadingPolicy;
import org.apache.flink.client.program.MiniClusterClient;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.MetricOptions;
import org.apache.flink.configuration.RestOptions;
import org.apache.flink.core.execution.SavepointFormatType;
import org.apache.flink.runtime.jobgraph.JobGraph;
import org.apache.flink.runtime.jobgraph.JobVertex;
import org.apache.flink.runtime.jobgraph.SavepointRestoreSettings;
import org.apache.flink.runtime.minicluster.MiniCluster;
import org.apache.flink.runtime.minicluster.MiniClusterConfiguration;

import java.io.File;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** MiniCluster-backed execution service used by the current embedded deployment. */
public class MiniClusterExecutionService implements ExecutionService {

    private static final long OPERATION_TIMEOUT_SECONDS = 60L;

    private final Map<String, RuntimeExecution> executions = new ConcurrentHashMap<>();
    private final FlinkRestRecoveryPointService recoveryPointService;

    public MiniClusterExecutionService() {
        this(new FlinkRestRecoveryPointService());
    }

    MiniClusterExecutionService(FlinkRestRecoveryPointService recoveryPointService) {
        this.recoveryPointService = java.util.Objects.requireNonNull(
                recoveryPointService, "recoveryPointService");
    }

    @Override
    public ExecutionHandle submit(
            FlinkPipelineExecution execution,
            String executionId,
            int taskInstanceId,
            String restorePath) throws Exception {
        return submit(execution, executionId, taskInstanceId, restorePath, null);
    }

    @Override
    public ExecutionHandle submit(
            FlinkPipelineExecution execution,
            String executionId,
            int taskInstanceId,
            String restorePath,
            ExecutionMode executionMode) throws Exception {
        if (execution == null || executionId == null || executionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Execution and executionId are required");
        }
        if (taskInstanceId <= 0) {
            throw new IllegalArgumentException("taskInstanceId must be positive");
        }
        if (executions.containsKey(executionId)) {
            throw new IllegalStateException("CDC execution already exists: " + executionId);
        }

        JobGraph jobGraph = execution.getJobGraph();
        JobID jobId = jobGraph.getJobID();
        String jobIdValue = jobId.toHexString();
        boolean captureBatchMetrics = executionMode == ExecutionMode.BATCH;
        if (captureBatchMetrics) {
            DataSyncExecutionMetricsRegistry.start(jobIdValue);
        }
        if (restorePath != null && !restorePath.trim().isEmpty()) {
            jobGraph.setSavepointRestoreSettings(SavepointRestoreSettings.forPath(restorePath, false));
        }
        int parallelism = Math.max(1, execution.getParallelism());
        for (JobVertex vertex : jobGraph.getVertices()) {
            parallelism = Math.max(parallelism, vertex.getParallelism());
        }

        Configuration configuration = new Configuration();
        ConnectorClassLoadingPolicy.configure(configuration);
        configuration.set(RestOptions.ADDRESS, "127.0.0.1");
        configuration.set(RestOptions.BIND_ADDRESS, "127.0.0.1");
        // Keep the JobManager metric cache fresh enough for short-lived batch jobs whose
        // source and final sink flush can finish between the default multi-second refreshes.
        configuration.set(MetricOptions.METRIC_FETCHER_UPDATE_INTERVAL, Duration.ofMillis(100));

        MiniClusterConfiguration miniClusterConfiguration =
                new MiniClusterConfiguration.Builder()
                        .setConfiguration(configuration)
                        .setNumTaskManagers(1)
                        .setNumSlotsPerTaskManager(parallelism)
                        .withRandomPorts()
                        .build();

        MiniCluster miniCluster = new MiniCluster(miniClusterConfiguration);
        TaskLogRegistry.registerJob(jobIdValue, TaskLogContext.currentTaskLogPath());
        TaskLogRegistry.registerClassLoader(Thread.currentThread().getContextClassLoader(), jobIdValue);
        MiniClusterClient client = null;
        try (TaskLogContext.Scope ignored = TaskLogContext.openWithJobId(jobIdValue)) {
            miniCluster.start();
            client = new MiniClusterClient(configuration, miniCluster);
            JobID submittedJobId = client.submitJob(jobGraph)
                    .get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!jobId.equals(submittedJobId)) {
                throw new IllegalStateException(
                        "Flink submitted a different JobID than the JobGraph: " + submittedJobId);
            }
            String restEndpoint = client.getWebInterfaceURL();

            ExecutionHandle handle = ExecutionHandle.builder()
                    .executionId(executionId)
                    .taskInstanceId(taskInstanceId)
                    .jobId(jobIdValue)
                    .deploymentMode("LOCAL_MINICLUSTER")
                    .clusterId(UUID.randomUUID().toString())
                    .restEndpoint(restEndpoint)
                    .submittedAt(System.currentTimeMillis())
                    .build();
            RuntimeExecution runtime = new RuntimeExecution(miniCluster, client, jobId);
            if (executions.putIfAbsent(executionId, runtime) != null) {
                throw new IllegalStateException("CDC execution already exists: " + executionId);
            }
            return handle;
        } catch (Exception exception) {
            TaskLogRegistry.unregisterJob(jobIdValue);
            if (captureBatchMetrics) {
                DataSyncExecutionMetricsRegistry.remove(jobIdValue);
            }
            closeAfterFailedSubmission(client, miniCluster, exception);
            throw exception;
        }
    }

    @Override
    public ExecutionState queryState(ExecutionHandle handle) throws Exception {
        RuntimeExecution runtime = requireRuntime(handle);
        synchronized (runtime) {
            runtime.ensureOpen();
            JobStatus status = runtime.client.getJobStatus(runtime.jobId)
                    .get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return ExecutionState.from(status);
        }
    }

    @Override
    public boolean areAllTasksRunning(ExecutionHandle handle) throws Exception {
        RuntimeExecution runtime = requireRuntime(handle);
        synchronized (runtime) {
            runtime.ensureOpen();
            return recoveryPointService.areAllTasksRunning(handle);
        }
    }

    @Override
    public String triggerSavepoint(ExecutionHandle handle) throws Exception {
        RuntimeExecution runtime = requireRuntime(handle);
        synchronized (runtime) {
            runtime.ensureOpen();
            return runtime.client.triggerSavepoint(
                    runtime.jobId, savepointDirectory(), SavepointFormatType.CANONICAL)
                    .get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Override
    public String stopWithSavepoint(ExecutionHandle handle) throws Exception {
        RuntimeExecution runtime = requireRuntime(handle);
        synchronized (runtime) {
            runtime.ensureOpen();
            return runtime.client.stopWithSavepoint(
                    runtime.jobId, false, savepointDirectory(), SavepointFormatType.CANONICAL)
                    .get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Override
    public RecoveryPointSnapshot getLatestCompletedCheckpoint(ExecutionHandle handle)
            throws Exception {
        RuntimeExecution runtime = requireRuntime(handle);
        synchronized (runtime) {
            runtime.ensureOpen();
            return recoveryPointService.latestCompletedCheckpoint(handle);
        }
    }

    @Override
    public void cancel(ExecutionHandle handle) throws Exception {
        String executionId = requireExecutionId(handle);
        RuntimeExecution runtime = executions.get(executionId);
        if (runtime == null) {
            // Cancellation is idempotent after an execution has already been released.
            return;
        }
        synchronized (runtime) {
            runtime.ensureOpen();
            runtime.client.cancel(runtime.jobId).get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Override
    public void release(ExecutionHandle handle) throws Exception {
        String executionId = requireExecutionId(handle);
        RuntimeExecution runtime = executions.get(executionId);
        if (runtime == null) {
            return;
        }

        synchronized (runtime) {
            try {
                runtime.close();
            } finally {
                // Keep a partially closed runtime registered so a later release() can retry it.
                if (runtime.isClosed()) {
                    executions.remove(executionId, runtime);
                    String jobId = runtime.jobId.toHexString();
                    TaskLogRegistry.unregisterJob(jobId);
                    DataSyncExecutionMetricsRegistry.remove(jobId);
                }
            }
        }
    }

    private String savepointDirectory() {
        String configured = System.getProperty("yak.ops.data-sync.savepoint-directory");
        if (configured == null || configured.trim().isEmpty()) {
            configured = System.getenv("YAK_OPS_DATA_SYNC_SAVEPOINT_DIRECTORY");
        }
        if (configured != null && !configured.trim().isEmpty()) {
            return configured.trim();
        }
        return new File(new File(System.getProperty("user.dir"), "data"),
                "yak-ops/data-sync/savepoints").toURI().toString();
    }

    private RuntimeExecution requireRuntime(ExecutionHandle handle) {
        String executionId = requireExecutionId(handle);
        RuntimeExecution runtime = executions.get(executionId);
        if (runtime == null) {
            throw new IllegalStateException("MiniCluster runtime not found: " + executionId);
        }
        return runtime;
    }

    private static String requireExecutionId(ExecutionHandle handle) {
        if (handle == null || handle.getExecutionId() == null || handle.getExecutionId().trim().isEmpty()) {
            throw new IllegalArgumentException("CDC execution handle is required");
        }
        return handle.getExecutionId();
    }

    private static void closeAfterFailedSubmission(
            MiniClusterClient client,
            MiniCluster miniCluster,
            Exception originalFailure) {
        if (client != null) {
            try {
                client.close();
            } catch (Exception cleanupFailure) {
                originalFailure.addSuppressed(cleanupFailure);
            }
        }
        try {
            miniCluster.closeAsync().get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException cleanupFailure) {
            Thread.currentThread().interrupt();
            originalFailure.addSuppressed(cleanupFailure);
        } catch (Exception cleanupFailure) {
            originalFailure.addSuppressed(cleanupFailure);
        }
    }

    private static final class RuntimeExecution {

        private final MiniCluster miniCluster;
        private final MiniClusterClient client;
        private final JobID jobId;

        private boolean clientClosed;
        private boolean miniClusterClosed;
        private CompletableFuture<Void> closeFuture;

        private RuntimeExecution(MiniCluster miniCluster, MiniClusterClient client, JobID jobId) {
            this.miniCluster = miniCluster;
            this.client = client;
            this.jobId = jobId;
        }

        private void ensureOpen() {
            if (clientClosed || miniClusterClosed) {
                throw new IllegalStateException("MiniCluster runtime is already being released: " + jobId);
            }
        }

        private void close() throws Exception {
            Exception failure = null;
            if (!clientClosed) {
                try {
                    client.close();
                    clientClosed = true;
                } catch (Exception exception) {
                    failure = exception;
                }
            }
            if (!miniClusterClosed) {
                try {
                    if (closeFuture == null) {
                        closeFuture = miniCluster.closeAsync();
                    }
                    closeFuture.get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    miniClusterClosed = true;
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    closeFuture = null;
                    if (failure == null) {
                        failure = exception;
                    } else {
                        failure.addSuppressed(exception);
                    }
                } catch (Exception exception) {
                    closeFuture = null;
                    if (failure == null) {
                        failure = exception;
                    } else {
                        failure.addSuppressed(exception);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }

        private boolean isClosed() {
            return clientClosed && miniClusterClosed;
        }
    }
}
