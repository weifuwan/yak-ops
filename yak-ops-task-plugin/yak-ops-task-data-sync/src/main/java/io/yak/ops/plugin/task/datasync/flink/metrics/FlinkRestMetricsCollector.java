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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.databind.JsonNode;

/** Collects CDC metrics exposed by the Flink JobManager REST API. */
@Slf4j
public final class FlinkRestMetricsCollector implements ExecutionMetricsCollector {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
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
            "numRecordsIn",
            "numRecordsOut",
            "numBytesIn",
            "numBytesOut",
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
        try {
            raw = collectRawMetrics(handle);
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
        ExecutionSnapshot snapshot = snapshotAssembler.assemble(
                raw,
                mappings == null ? List.of() : mappings,
                System.currentTimeMillis());
        log.info(
                "Flink metrics snapshot assembled, taskInstanceId={}, executionId={}, jobId={}, rawCounters={}, sourceOffsets={}, metricsState={}, readRecords={}, snapshotRecords={}, incrementalRecords={}, committedRecords={}, tables={}",
                handle.getTaskInstanceId(),
                handle.getExecutionId(),
                handle.getJobId(),
                raw.counters(),
                raw.sourceOffsets(),
                snapshot.getMetricsState(),
                snapshot.getReadRecords(),
                snapshot.getSnapshotRecords(),
                snapshot.getIncrementalRecords(),
                snapshot.getCommittedRecords(),
                snapshot.getTables());
        return snapshot;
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
        return new RawFlinkMetrics(counters, raw.sourceOffsets());
    }

    private RawFlinkMetrics collectRawMetrics(ExecutionHandle handle)
            throws IOException, InterruptedException {
        String jobId = handle.getJobId();
        String baseUrl = FlinkRestClient.normalizeBaseUrl(handle.getRestEndpoint());
        JsonNode vertices = restClient.getJson(
                baseUrl + "/jobs/" + jobId, REQUEST_TIMEOUT).path("vertices");
        if (!vertices.isArray()) {
            throw new IOException("Flink REST job response does not contain a vertices array, jobId=" + jobId);
        }

        Map<String, Long> counters = new LinkedHashMap<>();
        List<DataSyncSourceOffset> sourceOffsets = new ArrayList<>();
        IOException lastFailure = null;
        int unavailableEndpoints = 0;

        for (JsonNode vertex : vertices) {
            String vertexId = vertex.path("id").asText();
            String vertexName = vertex.path("name").asText();
            if (StringUtils.isBlank(vertexId)) {
                log.debug("Skipping Flink vertex without an id, jobId={}", jobId);
                continue;
            }

            int parallelism = vertex.path("parallelism").asInt(1);
            log.info(
                    "Flink metrics vertex discovered, jobId={}, vertexName={}, vertexId={}, parallelism={}",
                    jobId,
                    vertexName,
                    vertexId,
                    parallelism);
            for (int subtask = 0; subtask < parallelism; subtask++) {
                String path = "/jobs/" + jobId + "/vertices/" + vertexId
                        + "/subtasks/" + subtask + "/metrics";
                try {
                    JsonNode values = getMetricValues(baseUrl, path, SUBTASK_METRICS);
                    log.info(
                            "Flink subtask metrics collected, jobId={}, vertexName={}, vertexId={}, subtask={}, metrics={}",
                            jobId,
                            vertexName,
                            vertexId,
                            subtask,
                            summarizeMetricValues(values));
                    collectSubtaskMetrics(
                            values, jobId, vertexId, subtask, counters, sourceOffsets);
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

            try {
                JsonNode coordinatorValues = getMetricValues(
                        baseUrl,
                        "/jobs/" + jobId + "/vertices/" + vertexId + "/jm-operator-metrics",
                        COORDINATOR_METRICS);
                log.info(
                        "Flink coordinator metrics collected, jobId={}, vertexName={}, vertexId={}, metrics={}",
                        jobId,
                        vertexName,
                        vertexId,
                        summarizeMetricValues(coordinatorValues));
                collectCoordinatorMetrics(jobId, vertexId, counters, coordinatorValues);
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
        if (unavailableEndpoints > 0) {
            log.debug("Some Flink metric endpoints are not ready, jobId={}, unavailableEndpoints={}",
                    jobId, unavailableEndpoints, lastFailure);
        } else if (counters.isEmpty() && sourceOffsets.isEmpty()) {
            log.debug("No supported Flink metrics are exposed yet, jobId={}", jobId);
        }

        log.info(
                "Flink raw metrics collection completed, jobId={}, counters={}, sourceOffsets={}, unavailableEndpoints={}",
                jobId,
                counters,
                sourceOffsets,
                unavailableEndpoints);
        return new RawFlinkMetrics(counters, sourceOffsets);
    }

    private void collectSubtaskMetrics(
            JsonNode values,
            String jobId,
            String vertexId,
            int subtask,
            Map<String, Long> counters,
            List<DataSyncSourceOffset> sourceOffsets) {
        if (values == null || !values.isArray()) {
            return;
        }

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
                log.debug("Ignoring non-numeric Flink metric, jobId={}, vertexId={}, subtask={}, metricId={}",
                        jobId, vertexId, subtask, metricId, exception);
            }
        }
    }

    private void collectCoordinatorMetrics(
            String jobId,
            String vertexId,
            Map<String, Long> counters,
            JsonNode values) {
        if (values == null || !values.isArray()) {
            return;
        }

        for (JsonNode metric : values) {
            String metricId = metric.path("id").asText();
            try {
                counters.put(vertexId + ".coordinator." + metricId,
                        Long.parseLong(metric.path("value").asText()));
            } catch (NumberFormatException exception) {
                log.debug("Ignoring non-numeric Flink coordinator metric, jobId={}, vertexId={}, metricId={}",
                        jobId, vertexId, metricId, exception);
            }
        }
    }

    private JsonNode getMetricValues(String baseUrl, String path, Set<String> supportedMetrics)
            throws IOException, InterruptedException {
        JsonNode available = restClient.getJson(baseUrl + path, REQUEST_TIMEOUT);
        if (!available.isArray()) {
            log.debug("Flink metrics endpoint did not return an array, endpoint={}", baseUrl + path);
            return null;
        }

        List<String> availableIds = available.findValuesAsText("id").stream()
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList());
        List<String> requestedIds = availableIds.stream()
                .filter(id -> supportedMetrics.contains(metricName(id)))
                .collect(Collectors.toList());
        String requested = requestedIds.stream()
                .map(id -> URLEncoder.encode(id, StandardCharsets.UTF_8))
                .collect(Collectors.joining(","));
        if (StringUtils.isBlank(requested)) {
            log.info(
                    "Flink REST metrics endpoint has no supported metrics, endpoint={}, supportedMetrics={}, availableMetricIds={}",
                    baseUrl + path,
                    supportedMetrics,
                    availableIds);
            return null;
        }
        JsonNode values = restClient.getJson(
                baseUrl + path + "?get=" + requested, REQUEST_TIMEOUT);
        log.info(
                "Flink REST metrics endpoint response, endpoint={}, requestedMetricIds={}, returnedMetrics={}",
                baseUrl + path,
                requestedIds,
                summarizeMetricValues(values));
        return values;
    }

    private static Map<String, String> summarizeMetricValues(JsonNode values) {
        Map<String, String> result = new LinkedHashMap<>();
        if (values == null || !values.isArray()) {
            return result;
        }
        for (JsonNode metric : values) {
            String id = metric.path("id").asText();
            if (StringUtils.isNotBlank(id)) {
                result.put(id, metric.path("value").asText());
            }
        }
        return result;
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
