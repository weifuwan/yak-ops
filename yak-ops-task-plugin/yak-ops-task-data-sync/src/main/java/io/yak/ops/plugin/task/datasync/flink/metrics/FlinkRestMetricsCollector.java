package io.yak.ops.plugin.task.datasync.flink.metrics;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.extract.master.transportor.DataSyncSourceOffset;
import io.yak.ops.plugin.task.datasync.execution.ExecutionHandle;
import io.yak.ops.plugin.task.datasync.flink.FlinkRestClient;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionMetricsCollector;
import io.yak.ops.plugin.task.datasync.metrics.ExecutionSnapshot;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;

import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/** Collects CDC metrics exposed by the Flink JobManager REST API. */
@Slf4j
public final class FlinkRestMetricsCollector implements ExecutionMetricsCollector {

    private static final Duration COLLECTION_TIMEOUT = Duration.ofSeconds(10);
    private static final String SOURCE_OFFSET = "yakOpsSourceOffset";
    private static final Set<String> EXECUTION_COUNTERS = Set.of(
            "numSnapshotRecords",
            "numInsertDMLRecords",
            "numUpdateDMLRecords",
            "numDeleteDMLRecords",
            "numDDLRecords",
            "numCommittedRecords",
            "numRecordsInErrors");

    private static final Set<String> SUBTASK_METRICS = Set.of(
            "numSnapshotRecords",
            "numInsertDMLRecords",
            "numUpdateDMLRecords",
            "numDeleteDMLRecords",
            "numDDLRecords",
            "numCommittedRecords",
            "numRecordsInErrors",
            SOURCE_OFFSET);

    private static final Set<String> COORDINATOR_METRICS = Set.of(
            "isSnapshotting",
            "isStreamReading",
            "numTablesSnapshotted",
            "numTablesRemaining",
            "numSnapshotSplitsProcessed",
            "numSnapshotSplitsRemaining",
            "numSnapshotSplitsFinished",
            "numSchemaTablesPrepared",
            "schemaPrepared");

    private final FlinkRestClient restClient;
    private final FlinkMetricsSnapshotAssembler snapshotAssembler = new FlinkMetricsSnapshotAssembler();

    public FlinkRestMetricsCollector() {
        this(new FlinkRestClient());
    }

    FlinkRestMetricsCollector(FlinkRestClient restClient) {
        this.restClient = Objects.requireNonNull(restClient, "restClient");
    }

    @Override
    public ExecutionSnapshot collect(ExecutionHandle handle) throws IOException, InterruptedException {
        validateHandle(handle);
        Map<String, Long> executionCounters =
                DataSyncExecutionMetricsRegistry.snapshot(handle.getJobId());
        boolean hasExecutionMetrics = !executionCounters.isEmpty();

        RawFlinkMetrics raw;
        try (MetricRequests requests = new MetricRequests(COLLECTION_TIMEOUT)) {
            raw = collectRawMetrics(handle, requests);
        } catch (IOException exception) {
            if (!hasExecutionMetrics) {
                throw exception;
            }
            log.warn(
                    "Flink REST metrics are unavailable; using execution-scoped batch counters, taskInstanceId={}, executionId={}, jobId={}",
                    handle.getTaskInstanceId(),
                    handle.getExecutionId(),
                    handle.getJobId(),
                    exception);
            raw = RawFlinkMetrics.ofCounters(Map.of());
        }

        if (hasExecutionMetrics) {
            raw = mergeExecutionCounters(raw, executionCounters);
        }
        return assembleSnapshot(handle, raw);
    }

    @Override
    public ExecutionSnapshot collectFinalBatch(ExecutionHandle handle)
            throws IOException, InterruptedException {
        validateHandle(handle);
        // Row counters are authoritative in the execution registry; REST is supplementary
        // for metadata such as split progress and source offsets.
        return collect(handle);
    }

    private void validateHandle(ExecutionHandle handle) {
        if (handle == null || StringUtils.isBlank(handle.getJobId())) {
            throw new IllegalArgumentException("Execution handle and Flink job id are required");
        }
    }

    private ExecutionSnapshot assembleSnapshot(ExecutionHandle handle, RawFlinkMetrics raw) {
        List<TableMapping> mappings = handle.getTableMappings();
        return snapshotAssembler.assemble(
                raw,
                mappings == null ? List.of() : mappings,
                System.currentTimeMillis());
    }

    private static RawFlinkMetrics mergeExecutionCounters(
            RawFlinkMetrics raw, Map<String, Long> executionCounters) {
        Set<String> authoritativeMetrics = executionCounters.keySet().stream()
                .map(FlinkRestMetricsCollector::metricName)
                .filter(EXECUTION_COUNTERS::contains)
                .collect(Collectors.toSet());
        Map<String, Long> counters = new LinkedHashMap<>(raw.counters());
        counters.entrySet().removeIf(entry ->
                authoritativeMetrics.contains(metricName(entry.getKey())));
        counters.putAll(executionCounters);
        return new RawFlinkMetrics(counters, raw.sourceOffsets(), raw.failedEndpoints());
    }

    private RawFlinkMetrics collectRawMetrics(ExecutionHandle handle, MetricRequests requests)
            throws IOException, InterruptedException {
        String jobId = handle.getJobId();
        String baseUrl = FlinkRestClient.normalizeBaseUrl(handle.getRestEndpoint());
        JsonNode vertices = restClient.getJson(
                baseUrl + "/jobs/" + jobId, requests.remaining()).path("vertices");
        if (!vertices.isArray()) {
            throw new IOException("Flink REST job response does not contain a vertices array, jobId=" + jobId);
        }

        Map<String, Long> counters = new LinkedHashMap<>();
        List<DataSyncSourceOffset> sourceOffsets = new ArrayList<>();
        IOException lastFailure = null;
        int unavailableEndpoints = 0;

        for (JsonNode vertex : vertices) {
            String vertexId = vertex.path("id").asText();
            if (StringUtils.isBlank(vertexId)) {
                log.debug("Skipping Flink vertex without an id, jobId={}", jobId);
                continue;
            }

            int parallelism = vertex.path("parallelism").asInt(1);
            Map<String, Long> vertexCounters = new LinkedHashMap<>();
            List<DataSyncSourceOffset> vertexOffsets = new ArrayList<>();
            int failuresBeforeVertex = unavailableEndpoints;
            int emptySubtasks = 0;
            for (int subtask = 0; subtask < parallelism; subtask++) {
                String path = "/jobs/" + jobId + "/vertices/" + vertexId
                        + "/subtasks/" + subtask + "/metrics";
                try {
                    JsonNode values = getMetricValues(requests, baseUrl + path, SUBTASK_METRICS);
                    if (values.isEmpty()) {
                        emptySubtasks++;
                    }
                    collectSubtaskMetrics(values, jobId, vertexId, subtask, vertexCounters, vertexOffsets);
                } catch (IOException exception) {
                    unavailableEndpoints++;
                    if (lastFailure == null) {
                        lastFailure = new IOException(
                                "Failed to collect Flink subtask metrics, jobId=" + jobId
                                        + ", vertexId=" + vertexId + ", subtask=" + subtask,
                                exception);
                    }
                }
            }
            if (emptySubtasks > 0 && emptySubtasks < parallelism && failuresBeforeVertex == unavailableEndpoints) {
                unavailableEndpoints += emptySubtasks;
                if (lastFailure == null) {
                    lastFailure = new IOException("Missing Flink subtask metrics for vertexId=" + vertexId);
                }
            }
            // A sum across only the surviving subtasks would undercount this vertex.
            if (failuresBeforeVertex == unavailableEndpoints) {
                counters.putAll(vertexCounters);
                sourceOffsets.addAll(vertexOffsets);
            }

            try {
                JsonNode coordinatorValues = getMetricValues(
                        requests, baseUrl + "/jobs/" + jobId + "/vertices/" + vertexId + "/jm-operator-metrics",
                        COORDINATOR_METRICS);
                collectCoordinatorMetrics(vertexId, counters, coordinatorValues);
            } catch (IOException exception) {
                unavailableEndpoints++;
                if (lastFailure == null) {
                    lastFailure = new IOException(
                            "Failed to collect Flink coordinator metrics, jobId=" + jobId
                                    + ", vertexId=" + vertexId,
                            exception);
                }
            }
        }

        if (counters.isEmpty() && sourceOffsets.isEmpty() && lastFailure != null) {
            throw lastFailure;
        }
        log.debug("Flink metrics collected, jobId={}, counters={}, offsets={}, failedEndpoints={}",
                jobId, counters.size(), sourceOffsets.size(), unavailableEndpoints, lastFailure);
        return new RawFlinkMetrics(counters, sourceOffsets, unavailableEndpoints);
    }

    private void collectSubtaskMetrics(
            JsonNode values,
            String jobId,
            String vertexId,
            int subtask,
            Map<String, Long> counters,
            List<DataSyncSourceOffset> sourceOffsets) throws IOException {
        for (JsonNode metric : values) {
            String metricId = metric.path("id").asText();
            String value = metric.path("value").asText();
            if (SOURCE_OFFSET.equals(metricName(metricId))) {
                try {
                    DataSyncSourceOffset offset = parseSourceOffset(value, vertexId, subtask);
                    if (offset != null) {
                        sourceOffsets.add(offset);
                    }
                } catch (IllegalArgumentException exception) {
                    log.debug("Ignoring malformed Flink source offset, jobId={}, vertexId={}, subtask={}",
                            jobId, vertexId, subtask, exception);
                }
                continue;
            }

            try {
                counters.put(vertexId + ".subtask." + subtask + "." + metricId, Long.parseLong(value));
            } catch (NumberFormatException exception) {
                throw new IOException("Invalid Flink counter for vertexId=" + vertexId + ", subtask=" + subtask);
            }
        }
    }

    private void collectCoordinatorMetrics(String vertexId, Map<String, Long> counters, JsonNode values)
            throws IOException {
        Map<String, Long> coordinator = new LinkedHashMap<>();
        for (JsonNode metric : values) {
            String metricId = metric.path("id").asText();
            try {
                coordinator.put(vertexId + ".coordinator." + metricId, Long.parseLong(metric.path("value").asText()));
            } catch (NumberFormatException exception) {
                throw new IOException("Invalid Flink coordinator counter for vertexId=" + vertexId);
            }
        }
        counters.putAll(coordinator);
    }

    private JsonNode getMetricValues(MetricRequests requests, String endpoint, Set<String> supportedMetrics)
            throws IOException, InterruptedException {
        JsonNode available = restClient.getJson(endpoint, requests.remaining());
        if (!available.isArray()) {
            throw new IOException("Expected Flink metric list at " + endpoint);
        }
        List<String> ids = available.findValuesAsText("id").stream()
                .filter(id -> supportedMetrics.contains(metricName(id)))
                .distinct()
                .toList();
        ArrayNode values = JsonNodeFactory.instance.arrayNode();
        if (ids.isEmpty()) {
            return values;
        }
        List<String> urls = MetricRequests.urls(endpoint, ids);
        Set<String> missing = new HashSet<>(ids);
        for (JsonNode batch : requests.fetch(urls, restClient::getJson)) {
            if (!batch.isArray()) {
                throw new IOException("Expected Flink metric values at " + endpoint);
            }
            for (JsonNode metric : batch) {
                String id = metric.path("id").asText();
                if (metric.hasNonNull("value") && missing.remove(id)) {
                    values.add(metric);
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new IOException("Missing " + missing.size() + " of " + ids.size() + " metrics at " + endpoint);
        }
        log.debug("Flink metric values, endpoint={}, ids={}, batches={}", endpoint, ids.size(), urls.size());
        return values;
    }

    private static String metricName(String metricId) {
        return metricId.substring(metricId.lastIndexOf('.') + 1);
    }

    private static DataSyncSourceOffset parseSourceOffset(String value, String vertexId, int subtask) {
        if (StringUtils.isBlank(value)) {
            return null;
        }

        String[] fields = value.split("\\|", -1);
        if (fields.length != 5) {
            throw new IllegalArgumentException("Expected five encoded source offset fields");
        }

        String type = decodeMetricField(fields[0]);
        String sourceKey = decodeMetricField(fields[1]);
        String displayValue = decodeMetricField(fields[2]);
        String positionValue = decodeMetricField(fields[3]);
        String unit = decodeMetricField(fields[4]);
        if (StringUtils.isAnyBlank(type, displayValue, positionValue)) {
            throw new IllegalArgumentException("Source offset type, display value and position are required");
        }
        new BigInteger(positionValue);

        String readerKey = vertexId + ".subtask." + subtask;
        String stableSourceKey = (StringUtils.isBlank(sourceKey) ? "default" : sourceKey)
                + "@" + readerKey;
        return DataSyncSourceOffset.builder()
                .sourceKey(stableSourceKey)
                .offsetType(type)
                .displayValue(displayValue)
                .positionValue(positionValue)
                .unit(unit)
                .build();
    }

    private static String decodeMetricField(String value) {
        return new String(java.util.Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
