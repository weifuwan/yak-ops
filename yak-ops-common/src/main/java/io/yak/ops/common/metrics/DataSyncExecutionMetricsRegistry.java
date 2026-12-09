package io.yak.ops.common.metrics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Keeps batch row counters available after Flink removes completed task metrics from its REST cache.
 *
 * <p>Only the latest attempt of each task/subtask contributes to a snapshot, so a failed attempt
 * that Flink restarts is not counted again.
 */
public final class DataSyncExecutionMetricsRegistry {

    private static final String[] SOURCE_METRICS = {
        "numSnapshotRecords",
        "numInsertDMLRecords",
        "numUpdateDMLRecords",
        "numDeleteDMLRecords",
        "numDDLRecords",
        "numRecordsInErrors"
    };

    private static final ConcurrentMap<String, ExecutionMetrics> EXECUTIONS = new ConcurrentHashMap<>();

    private DataSyncExecutionMetricsRegistry() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static void start(String jobId) {
        if (isBlank(jobId)) {
            return;
        }

        EXECUTIONS.put(jobId, new ExecutionMetrics());
    }

    public static boolean isRegistered(String jobId) {
        return !isBlank(jobId) && EXECUTIONS.containsKey(jobId);
    }

    public static void remove(String jobId) {
        if (!isBlank(jobId)) {
            EXECUTIONS.remove(jobId);
        }
    }

    public static Map<String, Long> snapshot(String jobId) {
        ExecutionMetrics metrics = isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        return metrics == null ? Collections.emptyMap() : metrics.snapshot();
    }

    public static void registerSource(String jobId) {
        ExecutionMetrics metrics = isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        if (metrics == null) {
            return;
        }
        for (String metricName : SOURCE_METRICS) {
            metrics.add("capability:source", 0, executionMetricId(metricName), 0L);
        }
    }

    public static void registerSink(String jobId) {
        ExecutionMetrics metrics = isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        if (metrics != null) {
            metrics.add("capability:sink", 0, executionMetricId("numCommittedRecords"), 0L);
        }
    }

    public static void recordSourceMetric(
            String jobId,
            Map<String, String> taskVariables,
            String namespace,
            String schema,
            String table,
            String metricName,
            long delta) {
        registerSource(jobId);
        recordMetric(jobId, taskVariables, namespace, schema, table, metricName, delta);
    }

    public static void recordSinkCommittedRows(
            String jobId,
            Map<String, String> taskVariables,
            String namespace,
            String schema,
            String table,
            long rows) {
        registerSink(jobId);
        recordMetric(jobId, taskVariables, namespace, schema, table, "numCommittedRecords", rows);
    }

    public static void registerTableMapping(String jobId, String sourceTable, String sinkTable) {
        ExecutionMetrics metrics = isBlank(jobId) ? null : EXECUTIONS.get(jobId);
        if (metrics == null) {
            return;
        }

        TableIdentifier source = TableIdentifier.parse(sourceTable);
        if (source != null) {
            String owner = "mapping:source:" + sourceTable;
            for (String metricName : SOURCE_METRICS) {
                metrics.add(owner, 0, tableMetricId(source, metricName), 0L);
            }
        }

        TableIdentifier sink = TableIdentifier.parse(sinkTable);
        if (sink != null) {
            metrics.add(
                    "mapping:sink:" + sinkTable,
                    0,
                    tableMetricId(sink, "numCommittedRecords"),
                    0L);
        }
    }

    private static void recordMetric(
            String jobId,
            Map<String, String> taskVariables,
            String namespace,
            String schema,
            String table,
            String metricName,
            long delta) {
        if (isBlank(jobId) || isBlank(metricName) || delta <= 0L) {
            return;
        }

        ExecutionMetrics metrics = EXECUTIONS.get(jobId);
        if (metrics == null) {
            return;
        }

        TaskAttempt attempt = TaskAttempt.from(taskVariables);
        metrics.add(attempt.owner(), attempt.number(), executionMetricId(metricName), delta);
        if (!isBlank(table)) {
            metrics.add(
                    attempt.owner(),
                    attempt.number(),
                    tableMetricId(new TableIdentifier(namespace, schema, table), metricName),
                    delta);
        }
    }

    private static String executionMetricId(String metricName) {
        return "yakOps.execution." + metricName;
    }

    private static String tableMetricId(TableIdentifier table, String metricName) {
        return "yakOps.namespace." + value(table.namespace())
                + ".schema." + value(table.schema())
                + ".table." + value(table.table())
                + "." + metricName;
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String metricVariable(Map<String, String> variables, String key) {
        String value = variables.get(key);
        if (isBlank(value) && key.length() > 2) {
            value = variables.get(key.substring(1, key.length() - 1));
        }
        return value;
    }

    private static int parseAttemptNumber(Map<String, String> variables) {
        String value = metricVariable(variables, "<task_attempt_num>");
        if (isBlank(value)) {
            value = metricVariable(variables, "<attempt_number>");
        }
        if (isBlank(value)) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static final class ExecutionMetrics {

        private final ConcurrentMap<String, TaskMetrics> tasks = new ConcurrentHashMap<>();

        private void add(String owner, int attemptNumber, String metricId, long delta) {
            TaskMetrics current = tasks.compute(owner, (ignored, existing) -> {
                if (existing == null || attemptNumber > existing.attemptNumber()) {
                    return new TaskMetrics(attemptNumber);
                }
                return existing;
            });
            if (current.attemptNumber() == attemptNumber) {
                current.add(metricId, delta);
            }
        }

        private Map<String, Long> snapshot() {
            Map<String, Long> result = new LinkedHashMap<>();
            for (TaskMetrics task : tasks.values()) {
                task.snapshot().forEach((metricId, value) -> result.merge(metricId, value, Long::sum));
            }
            return Collections.unmodifiableMap(result);
        }
    }

    private static final class TaskMetrics {

        private final int attemptNumber;
        private final ConcurrentMap<String, LongAdder> counters = new ConcurrentHashMap<>();

        private TaskMetrics(int attemptNumber) {
            this.attemptNumber = attemptNumber;
        }

        private int attemptNumber() {
            return attemptNumber;
        }

        private void add(String metricId, long delta) {
            counters.computeIfAbsent(metricId, ignored -> new LongAdder()).add(delta);
        }

        private Map<String, Long> snapshot() {
            Map<String, Long> result = new LinkedHashMap<>();
            counters.forEach((metricId, counter) -> result.put(metricId, counter.sum()));
            return result;
        }
    }

    private static final class TaskAttempt {

        private final String owner;
        private final int number;

        private TaskAttempt(String owner, int number) {
            this.owner = owner;
            this.number = number;
        }

        private String owner() {
            return owner;
        }

        private int number() {
            return number;
        }

        private static TaskAttempt from(Map<String, String> taskVariables) {
            Map<String, String> variables =
                    taskVariables == null ? Collections.emptyMap() : taskVariables;
            String taskId = metricVariable(variables, "<task_id>");
            String taskName = metricVariable(variables, "<task_name>");
            String subtask = metricVariable(variables, "<subtask_index>");
            String owner = !isBlank(taskId)
                    ? taskId + ":" + value(subtask)
                    : (!isBlank(taskName) ? taskName + ":" + value(subtask) : "default");
            return new TaskAttempt(owner, parseAttemptNumber(variables));
        }
    }

    private static final class TableIdentifier {

        private final String namespace;
        private final String schema;
        private final String table;

        private TableIdentifier(String namespace, String schema, String table) {
            this.namespace = namespace;
            this.schema = schema;
            this.table = table;
        }

        private String namespace() {
            return namespace;
        }

        private String schema() {
            return schema;
        }

        private String table() {
            return table;
        }

        private static TableIdentifier parse(String identifier) {
            if (isBlank(identifier)) {
                return null;
            }
            String normalized = identifier.trim();
            int lastDot = normalized.lastIndexOf('.');
            if (lastDot < 0) {
                return new TableIdentifier("", "", normalized);
            }

            String table = normalized.substring(lastDot + 1);
            String parent = normalized.substring(0, lastDot);
            int previousDot = parent.lastIndexOf('.');
            if (previousDot < 0) {
                return new TableIdentifier(parent, "", table);
            }
            return new TableIdentifier(
                    parent.substring(0, previousDot),
                    parent.substring(previousDot + 1),
                    table);
        }
    }

}
