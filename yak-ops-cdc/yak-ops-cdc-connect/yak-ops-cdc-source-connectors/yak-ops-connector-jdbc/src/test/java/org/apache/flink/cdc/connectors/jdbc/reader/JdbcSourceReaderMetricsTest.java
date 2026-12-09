package org.apache.flink.cdc.connectors.jdbc.reader;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.metrics.SimpleCounter;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JdbcSourceReaderMetricsTest {

    @Test
    void retainsExecutionAndTableCountersAfterReaderFinishes() {
        String jobId = "jdbc-source-reader-metrics";
        DataSyncExecutionMetricsRegistry.start(jobId);
        try {
            MetricGroup root = mock(MetricGroup.class);
            MetricGroup tableGroup = mock(MetricGroup.class);
            SimpleCounter rootCounter = new SimpleCounter();
            SimpleCounter tableCounter = new SimpleCounter();
            SimpleCounter emptyCounter = new SimpleCounter();
            MetricGroup emptyGroup = mock(MetricGroup.class);
            when(root.getAllVariables()).thenReturn(Map.of(
                    "<job_id>", jobId,
                    "<task_id>", "jdbc-source",
                    "<subtask_index>", "0",
                    "<task_attempt_num>", "0"));
            when(root.counter("numSnapshotRecords")).thenReturn(rootCounter);
            when(root.addGroup(anyString(), anyString())).thenReturn(tableGroup);
            when(tableGroup.addGroup(anyString(), anyString())).thenReturn(tableGroup);
            when(tableGroup.addGroup("table", "empty_orders")).thenReturn(emptyGroup);
            when(tableGroup.counter("numSnapshotRecords")).thenReturn(tableCounter);
            when(emptyGroup.counter("numSnapshotRecords")).thenReturn(emptyCounter);

            TableId table = TableId.tableId("source_db", "orders");
            TableId emptyTable = TableId.tableId("source_db", "empty_orders");
            JdbcSourceReaderMetrics metrics = new JdbcSourceReaderMetrics(root);
            metrics.registerTable(table);
            metrics.registerTable(emptyTable);
            for (int i = 0; i < 2_006; i++) {
                metrics.recordRead(table);
            }
            metrics.logSummary();

            Map<String, Long> snapshot = DataSyncExecutionMetricsRegistry.snapshot(jobId);
            assertEquals(2_006L, rootCounter.getCount());
            assertEquals(2_006L, tableCounter.getCount());
            assertEquals(0L, emptyCounter.getCount());
            assertEquals(2_006L, snapshot.get("yakOps.execution.numSnapshotRecords"));
            assertEquals(2_006L, snapshot.get(tableMetricId(table)));
            assertEquals(0L, snapshot.get(tableMetricId(emptyTable)));
        } finally {
            DataSyncExecutionMetricsRegistry.remove(jobId);
        }
        assertFalse(DataSyncExecutionMetricsRegistry.isRegistered(jobId));
    }

    private static String tableMetricId(TableId table) {
        return "yakOps.namespace." + (table.getNamespace() == null ? "" : table.getNamespace())
                + ".schema." + (table.getSchemaName() == null ? "" : table.getSchemaName())
                + ".table." + table.getTableName() + ".numSnapshotRecords";
    }
}
