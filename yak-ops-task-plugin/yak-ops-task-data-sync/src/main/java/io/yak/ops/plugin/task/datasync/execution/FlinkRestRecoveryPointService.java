package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.datasync.flink.FlinkRestClient;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;

/** Reads the latest completed checkpoint from the public Flink REST API. */
public class FlinkRestRecoveryPointService {

    private final FlinkRestClient restClient;

    public FlinkRestRecoveryPointService() {
        this(new FlinkRestClient());
    }

    FlinkRestRecoveryPointService(HttpClient httpClient) {
        this(new FlinkRestClient(httpClient));
    }

    FlinkRestRecoveryPointService(FlinkRestClient restClient) {
        this.restClient = restClient;
    }

    public RecoveryPointSnapshot latestCompletedCheckpoint(ExecutionHandle handle)
            throws IOException, InterruptedException {
        if (handle == null || handle.getRestEndpoint() == null || handle.getJobId() == null) {
            throw new IllegalArgumentException("Flink REST endpoint and job id are required");
        }
        String baseUrl = FlinkRestClient.normalizeBaseUrl(handle.getRestEndpoint());
        JsonNode completed = restClient.getJson(
                baseUrl + "/jobs/" + handle.getJobId() + "/checkpoints",
                Duration.ofSeconds(5)).path("latest").path("completed");
        if (completed.isMissingNode() || completed.isNull()) {
            return null;
        }
        JsonNode statusNode = completed.get("status");
        String status = statusNode == null || statusNode.isNull() ? "COMPLETED" : statusNode.asText();
        JsonNode checkpointIdNode = completed.get("id");
        String checkpointId = checkpointIdNode == null || checkpointIdNode.isNull()
                ? "" : checkpointIdNode.asText();
        JsonNode restorePathNode = completed.get("external_path");
        String restorePath = restorePathNode == null || restorePathNode.isNull()
                ? "" : restorePathNode.asText();
        long completedAt = completed.path("latest_ack_timestamp")
                .asLong(completed.path("trigger_timestamp").asLong(0L));
        if (completed.path("is_savepoint").asBoolean(false)) {
            return null;
        }
        if (completedAt <= 0L) {
            completedAt = completed.path("trigger_timestamp").asLong(0L);
        }
        if (!"COMPLETED".equalsIgnoreCase(status)
                || checkpointId.trim().isEmpty()
                || restorePath.trim().isEmpty()
                || completedAt <= 0L) {
            return null;
        }

        String recoveryPointId = handle.getExecutionId() + ":checkpoint:" + checkpointId;
        return RecoveryPointSnapshot.builder()
                .recoveryPointId(recoveryPointId)
                .checkpointId(checkpointId)
                .recoveryType("CHECKPOINT")
                .restorePath(restorePath)
                .completedAt(completedAt)
                .build();
    }
}
