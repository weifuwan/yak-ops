package io.yak.ops.plugin.task.datasync.execution;

import io.yak.ops.plugin.task.datasync.flink.FlinkRestClient;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;

import org.apache.commons.lang3.StringUtils;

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
        this.restClient = java.util.Objects.requireNonNull(restClient, "restClient");
    }

    public RecoveryPointSnapshot latestCompletedCheckpoint(ExecutionHandle handle)
            throws IOException, InterruptedException {
        if (handle == null
                || StringUtils.isAnyBlank(
                        handle.getExecutionId(), handle.getRestEndpoint(), handle.getJobId())) {
            throw new IllegalArgumentException("Execution id, Flink REST endpoint and job id are required");
        }

        String baseUrl = FlinkRestClient.normalizeBaseUrl(handle.getRestEndpoint());
        JsonNode response = restClient.getJson(
                baseUrl + "/jobs/" + handle.getJobId() + "/checkpoints",
                Duration.ofSeconds(5));
        JsonNode completed = response.path("latest").path("completed");
        if (completed.isMissingNode() || completed.isNull()) {
            return null;
        }
        if (!completed.isObject()) {
            throw new IOException("Flink REST returned an invalid latest completed checkpoint");
        }

        JsonNode statusNode = completed.get("status");
        if (statusNode == null || !statusNode.isTextual()) {
            throw new IOException("Flink REST completed checkpoint is missing its status");
        }
        if (!"COMPLETED".equalsIgnoreCase(statusNode.asText())) {
            return null;
        }
        if (completed.path("is_savepoint").asBoolean(false)) {
            return null;
        }

        JsonNode checkpointIdNode = completed.get("id");
        JsonNode restorePathNode = completed.get("external_path");
        if (checkpointIdNode == null || checkpointIdNode.isNull() || !checkpointIdNode.isValueNode()
                || restorePathNode == null || !restorePathNode.isTextual()
                || StringUtils.isBlank(restorePathNode.asText())) {
            throw new IOException("Flink REST completed checkpoint is missing its id or external path");
        }

        String checkpointId = checkpointIdNode.asText();
        String restorePath = restorePathNode.asText();
        if (StringUtils.isBlank(checkpointId)) {
            throw new IOException("Flink REST completed checkpoint id is empty");
        }

        long completedAt = completed.path("latest_ack_timestamp").asLong(0L);
        if (completedAt <= 0L) {
            completedAt = completed.path("trigger_timestamp").asLong(0L);
        }
        if (completedAt <= 0L) {
            throw new IOException("Flink REST completed checkpoint is missing a valid completion timestamp");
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
