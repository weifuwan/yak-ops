package io.yak.ops.common.metrics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Aggregates the latest attempt of each Flink task within one batch execution. */
final class DataSyncExecutionMetrics {

    private static final Logger LOG = LoggerFactory.getLogger(DataSyncExecutionMetrics.class);

    private static final String[] SOURCE_METRICS = {
        "numSnapshotRecords",
        "numInsertDMLRecords",
        "numUpdateDMLRecords",
        "numDeleteDMLRecords",
        "numDDLRecords",
        "numRecordsInErrors"
    };

    private static final String[] SINK_METRICS = {"numCommittedRecords"};

    private final String jobId;
    private final ConcurrentMap<String, LongAdder> registeredCounters = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, DataSyncTaskMetrics> tasks = new ConcurrentHashMap<>();
    private final AtomicLong unidentifiedTaskSequence = new AtomicLong();

    private volatile boolean sourceRegistered;
    private volatile boolean sinkRegistered;

    DataSyncExecutionMetrics(String jobId) {
        this.jobId = jobId;
    }

    void registerSource() {
        registerExecutionCounters(SOURCE_METRICS);
        sourceRegistered = true;
    }

    void registerSink() {
        registerExecutionCounters(SINK_METRICS);
        sinkRegistered = true;
    }

    DataSyncTaskMetrics registerTask(Map<String, String> taskVariables) {
        Map<String, String> variables =
                taskVariables == null ? Collections.emptyMap() : taskVariables;

        String taskId = metricVariable(variables, "<task_id>");
        if (StringUtils.isBlank(taskId)) {
            taskId = metricVariable(variables, "<operator_id>");
        }
        if (StringUtils.isBlank(taskId)) {
            taskId = metricVariable(variables, "<task_name>");
        }

        String subtaskIndex = metricVariable(variables, "<subtask_index>");
        int attemptNumber = parseAttemptNumber(variables);

        if (StringUtils.isBlank(taskId) || StringUtils.isBlank(subtaskIndex)) {
            String owner = "unidentified:" + unidentifiedTaskSequence.incrementAndGet();
            LOG.warn(
                    "Flink task identity is incomplete; attempt de-duplication is unavailable, jobId={}, taskVariables={}",
                    jobId,
                    variables);
            DataSyncTaskMetrics taskMetrics = new DataSyncTaskMetrics(attemptNumber);
            tasks.put(owner, taskMetrics);
            return taskMetrics;
        }

        String owner = taskId + ":" + subtaskIndex;
        DataSyncTaskMetrics current = tasks.compute(
                owner,
                (ignored, existing) -> existing == null || attemptNumber > existing.getAttemptNumber()
                        ? new DataSyncTaskMetrics(attemptNumber)
                        : existing);
        return current.getAttemptNumber() == attemptNumber
                ? current
                : DataSyncTaskMetrics.noop();
    }

    void registerTableMapping(String sourceTable, String sinkTable) {
        registerTableCounters(sourceTable, SOURCE_METRICS);
        registerTableCounters(sinkTable, SINK_METRICS);
    }

    Map<String, Long> snapshot() {
        Map<String, Long> result = new LinkedHashMap<>();
        registeredCounters.forEach((metricId, counter) -> {
            boolean sinkMetric = metricId.endsWith(".numCommittedRecords");
            if (sinkMetric ? sinkRegistered : sourceRegistered) {
                result.put(metricId, counter.sum());
            }
        });
        tasks.values().forEach(task -> task.mergeInto(result));
        return Collections.unmodifiableMap(result);
    }

    private void registerExecutionCounters(String[] metricNames) {
        for (String metricName : metricNames) {
            registerCounter(DataSyncTaskMetrics.executionMetricId(metricName));
        }
    }

    private void registerTableCounters(String identifier, String[] metricNames) {
        if (StringUtils.isBlank(identifier)) {
            return;
        }

        String normalized = identifier.trim();
        int lastDot = normalized.lastIndexOf('.');
        String table = lastDot < 0 ? normalized : normalized.substring(lastDot + 1);
        String parent = lastDot < 0 ? "" : normalized.substring(0, lastDot);
        int previousDot = parent.lastIndexOf('.');
        String namespace = previousDot < 0 ? parent : parent.substring(0, previousDot);
        String schema = previousDot < 0 ? "" : parent.substring(previousDot + 1);

        for (String metricName : metricNames) {
            registerCounter(DataSyncTaskMetrics.tableMetricId(
                    namespace, schema, table, metricName));
        }
    }

    private void registerCounter(String metricId) {
        registeredCounters.computeIfAbsent(metricId, ignored -> new LongAdder());
    }

    private int parseAttemptNumber(Map<String, String> variables) {
        String value = metricVariable(variables, "<task_attempt_num>");
        if (StringUtils.isBlank(value)) {
            value = metricVariable(variables, "<attempt_number>");
        }
        if (StringUtils.isBlank(value)) {
            return 0;
        }

        try {
            int attemptNumber = Integer.parseInt(value);
            if (attemptNumber >= 0) {
                return attemptNumber;
            }
        } catch (NumberFormatException exception) {
            LOG.warn("Invalid Flink task attempt number, jobId={}, value={}", jobId, value);
        }
        return 0;
    }

    private static String metricVariable(Map<String, String> variables, String key) {
        String value = variables.get(key);
        if (StringUtils.isBlank(value)) {
            value = variables.get(key.substring(1, key.length() - 1));
        }
        return StringUtils.trimToNull(value);
    }
}
