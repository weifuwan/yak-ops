package io.yak.ops.plugin.task.datasync.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncTaskMetrics;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DataSyncExecutionMetricsRegistryTest {

    @Test
    void isolatesExecutionsAndKeepsOnlyTheLatestTaskAttempt() {
        DataSyncExecutionMetricsRegistry.start("job-1");
        DataSyncExecutionMetricsRegistry.start("job-2");
        try {
            Map<String, String> sourceAttemptZeroVariables = variables("source-vertex", "0", "0");
            Map<String, String> sourceAttemptOneVariables = variables("source-vertex", "0", "1");
            Map<String, String> sinkAttemptZeroVariables = variables("sink-vertex", "0", "0");

            DataSyncExecutionMetricsRegistry.registerTableMapping(
                    "job-1", "source_db.orders", "target_db.orders_target");

            DataSyncTaskMetrics sourceAttemptZero =
                    DataSyncExecutionMetricsRegistry.registerSource("job-1", sourceAttemptZeroVariables);
            sourceAttemptZero.counter("numSnapshotRecords").add(10L);
            sourceAttemptZero.tableCounter("numSnapshotRecords", "source_db", "", "orders").add(10L);
            sourceAttemptZero.counter("numInsertDMLRecords").add(3L);
            sourceAttemptZero.tableCounter("numInsertDMLRecords", "source_db", "", "orders").add(3L);

            DataSyncTaskMetrics sourceAttemptOne =
                    DataSyncExecutionMetricsRegistry.registerSource("job-1", sourceAttemptOneVariables);
            sourceAttemptOne.counter("numSnapshotRecords").add(4L);
            sourceAttemptOne.tableCounter("numSnapshotRecords", "source_db", "", "orders").add(4L);
            sourceAttemptOne.counter("numInsertDMLRecords").add(3L);
            sourceAttemptOne.tableCounter("numInsertDMLRecords", "source_db", "", "orders").add(3L);

            // A late update from the superseded attempt must not enter the current snapshot.
            sourceAttemptZero.counter("numSnapshotRecords").add(100L);
            sourceAttemptZero.tableCounter("numSnapshotRecords", "source_db", "", "orders").add(100L);

            DataSyncTaskMetrics sinkAttemptZero =
                    DataSyncExecutionMetricsRegistry.registerSink("job-1", sinkAttemptZeroVariables);
            sinkAttemptZero.counter("numCommittedRecords").add(7L);
            sinkAttemptZero.tableCounter(
                    "numCommittedRecords", "", "target_db", "orders_target").add(7L);

            Map<String, Long> first = DataSyncExecutionMetricsRegistry.snapshot("job-1");
            Map<String, Long> second = DataSyncExecutionMetricsRegistry.snapshot("job-2");

            assertEquals(4L, first.get("yakOps.execution.numSnapshotRecords"));
            assertEquals(3L, first.get("yakOps.execution.numInsertDMLRecords"));
            assertEquals(0L, first.get("yakOps.execution.numDeleteDMLRecords"));
            assertEquals(7L, first.get("yakOps.execution.numCommittedRecords"));
            assertEquals(4L, first.get("yakOps.namespace.source_db.schema..table.orders.numSnapshotRecords"));
            assertEquals(0L, first.get("yakOps.namespace.source_db.schema..table.orders.numDeleteDMLRecords"));
            assertEquals(7L, first.get("yakOps.namespace..schema.target_db.table.orders_target.numCommittedRecords"));
            assertTrue(second.isEmpty());
        } finally {
            DataSyncExecutionMetricsRegistry.remove("job-1");
            DataSyncExecutionMetricsRegistry.remove("job-2");
        }

        assertFalse(DataSyncExecutionMetricsRegistry.isRegistered("job-1"));
        assertFalse(DataSyncExecutionMetricsRegistry.isRegistered("job-2"));
    }

    @Test
    void exposesOnlyCountersForInitializedConnectors() {
        DataSyncExecutionMetricsRegistry.start("job-capabilities");
        try {
            DataSyncExecutionMetricsRegistry.registerTableMapping(
                    "job-capabilities", "source_db.orders", "target_db.orders_target");
            assertTrue(DataSyncExecutionMetricsRegistry.snapshot("job-capabilities").isEmpty());

            DataSyncExecutionMetricsRegistry.registerSource(
                    "job-capabilities", variables("source-vertex", "0", "0"));
            Map<String, Long> sourceSnapshot =
                    DataSyncExecutionMetricsRegistry.snapshot("job-capabilities");
            assertTrue(sourceSnapshot.containsKey("yakOps.execution.numSnapshotRecords"));
            assertFalse(sourceSnapshot.containsKey("yakOps.execution.numCommittedRecords"));
            assertFalse(sourceSnapshot.containsKey(
                    "yakOps.namespace.target_db.schema..table.orders_target.numCommittedRecords"));

            DataSyncExecutionMetricsRegistry.registerSink(
                    "job-capabilities", variables("sink-vertex", "0", "0"));
            Map<String, Long> completeSnapshot =
                    DataSyncExecutionMetricsRegistry.snapshot("job-capabilities");
            assertTrue(completeSnapshot.containsKey("yakOps.execution.numCommittedRecords"));
            assertTrue(completeSnapshot.containsKey(
                    "yakOps.namespace.target_db.schema..table.orders_target.numCommittedRecords"));
        } finally {
            DataSyncExecutionMetricsRegistry.remove("job-capabilities");
        }
    }

    @Test
    void aggregatesParallelSubtasksAndReturnsNoopOutsideRegisteredExecutions() {
        DataSyncExecutionMetricsRegistry.start("job-parallel");
        try {
            DataSyncTaskMetrics subtaskZero =
                    DataSyncExecutionMetricsRegistry.registerSource(
                            "job-parallel", variables("source-vertex", "0", "0"));
            DataSyncTaskMetrics subtaskOne =
                    DataSyncExecutionMetricsRegistry.registerSource(
                            "job-parallel", variables("source-vertex", "1", "0"));

            subtaskZero.counter("numSnapshotRecords").add(2L);
            subtaskOne.counter("numSnapshotRecords").add(3L);

            assertEquals(
                    5L,
                    DataSyncExecutionMetricsRegistry.snapshot("job-parallel")
                            .get("yakOps.execution.numSnapshotRecords"));

            DataSyncTaskMetrics noop =
                    DataSyncExecutionMetricsRegistry.registerSource(
                            "missing-job", variables("source-vertex", "0", "0"));
            assertFalse(noop.isEnabled());
            noop.counter("numSnapshotRecords").add(100L);
            assertEquals(5L,
                    DataSyncExecutionMetricsRegistry.snapshot("job-parallel")
                            .get("yakOps.execution.numSnapshotRecords"));
        } finally {
            DataSyncExecutionMetricsRegistry.remove("job-parallel");
        }
    }

    private static Map<String, String> variables(
            String taskId, String subtaskIndex, String attemptNumber) {
        Map<String, String> variables = new HashMap<>();
        variables.put("<task_id>", taskId);
        variables.put("<subtask_index>", subtaskIndex);
        variables.put("<task_attempt_num>", attemptNumber);
        return variables;
    }
}
