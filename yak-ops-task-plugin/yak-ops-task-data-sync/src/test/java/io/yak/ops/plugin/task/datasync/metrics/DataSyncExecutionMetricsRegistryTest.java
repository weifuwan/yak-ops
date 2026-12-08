package io.yak.ops.plugin.task.datasync.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;

import java.util.Map;

import org.junit.jupiter.api.Test;

class DataSyncExecutionMetricsRegistryTest {

    @Test
    void isolatesExecutionsAndUsesOnlyTheLatestTaskAttempt() {
        DataSyncExecutionMetricsRegistry.start("job-1");
        DataSyncExecutionMetricsRegistry.start("job-2");
        try {
            Map<String, String> sourceAttemptZero = Map.of(
                    "<task_id>", "source-vertex",
                    "<subtask_index>", "0",
                    "<task_attempt_num>", "0");
            Map<String, String> sourceAttemptOne = Map.of(
                    "<task_id>", "source-vertex",
                    "<subtask_index>", "0",
                    "<task_attempt_num>", "1");
            Map<String, String> sinkAttemptZero = Map.of(
                    "<task_id>", "sink-vertex",
                    "<subtask_index>", "0",
                    "<task_attempt_num>", "0");

            DataSyncExecutionMetricsRegistry.registerTableMapping(
                    "job-1", "source_db.orders", "target_db.orders_target");
            DataSyncExecutionMetricsRegistry.recordSourceMetric(
                    "job-1", sourceAttemptZero, "source_db", "", "orders",
                    "numSnapshotRecords", 10L);
            DataSyncExecutionMetricsRegistry.recordSourceMetric(
                    "job-1", sourceAttemptZero, "source_db", "", "orders",
                    "numInsertDMLRecords", 3L);
            DataSyncExecutionMetricsRegistry.recordSourceMetric(
                    "job-1", sourceAttemptOne, "source_db", "", "orders",
                    "numSnapshotRecords", 4L);
            DataSyncExecutionMetricsRegistry.recordSourceMetric(
                    "job-1", sourceAttemptOne, "source_db", "", "orders",
                    "numInsertDMLRecords", 3L);
            DataSyncExecutionMetricsRegistry.recordSourceMetric(
                    "job-1", sourceAttemptZero, "source_db", "", "orders",
                    "numSnapshotRecords", 100L);
            DataSyncExecutionMetricsRegistry.recordSinkCommittedRows(
                    "job-1", sinkAttemptZero, "", "target_db", "orders_target", 7L);

            Map<String, Long> first = DataSyncExecutionMetricsRegistry.snapshot("job-1");
            Map<String, Long> second = DataSyncExecutionMetricsRegistry.snapshot("job-2");

            assertEquals(4L, first.get("yakOps.execution.numSnapshotRecords"));
            assertEquals(3L, first.get("yakOps.execution.numInsertDMLRecords"));
            assertEquals(7L, first.get("yakOps.execution.numCommittedRecords"));
            assertEquals(4L, first.get("yakOps.namespace.source_db.schema..table.orders.numSnapshotRecords"));
            assertEquals(7L, first.get("yakOps.namespace..schema.target_db.table.orders_target.numCommittedRecords"));
            assertEquals(0L, second.get("yakOps.execution.numSnapshotRecords"));
            assertEquals(0L, second.get("yakOps.execution.numCommittedRecords"));
        } finally {
            DataSyncExecutionMetricsRegistry.remove("job-1");
            DataSyncExecutionMetricsRegistry.remove("job-2");
        }

        assertFalse(DataSyncExecutionMetricsRegistry.isRegistered("job-1"));
        assertFalse(DataSyncExecutionMetricsRegistry.isRegistered("job-2"));
    }
}
