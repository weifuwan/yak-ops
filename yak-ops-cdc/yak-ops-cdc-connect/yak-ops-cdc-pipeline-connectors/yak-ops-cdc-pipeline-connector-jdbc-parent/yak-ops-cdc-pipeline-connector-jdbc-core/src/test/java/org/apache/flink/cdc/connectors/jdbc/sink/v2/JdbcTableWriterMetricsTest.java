package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.connectors.jdbc.internal.JdbcOutputFormatBuilder;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.output.RichJdbcOutputFormat;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JdbcTableWriterMetricsTest {

    private static final String JOB_ID = "jdbc-table-writer-metrics-test";

    @BeforeEach
    void startExecutionMetrics() {
        DataSyncExecutionMetricsRegistry.start(JOB_ID);
    }

    @AfterEach
    void clearExecutionMetrics() {
        DataSyncExecutionMetricsRegistry.remove(JOB_ID);
    }

    private static void configureMetricVariables(MetricGroup metricGroup) {
        when(metricGroup.getAllVariables()).thenReturn(Map.of(
                "<job_id>", JOB_ID,
                "<task_id>", "jdbc-sink",
                "<subtask_index>", "0",
                "<task_attempt_num>", "0"));
    }

    @Test
    void countsRecordsOnlyAfterSuccessfulFlush() throws Exception {
        TableId tableId = TableId.tableId("orders");
        Schema schema = mock(Schema.class);
        JdbcOutputFormatBuilder builder = mock(JdbcOutputFormatBuilder.class);
        RichJdbcOutputFormat outputFormat = mock(RichJdbcOutputFormat.class);
        MetricGroup metricGroup = mock(MetricGroup.class);
        MetricGroup tableMetricGroup = mock(MetricGroup.class);
        Counter tableCounter = mock(Counter.class);
        Counter executionCounter = mock(Counter.class);
        when(builder.build(tableId, schema)).thenReturn(outputFormat);
        configureMetricVariables(metricGroup);
        when(metricGroup.addGroup(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(tableMetricGroup);
        when(tableMetricGroup.addGroup(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(tableMetricGroup);
        when(tableMetricGroup.counter("numCommittedRecords")).thenReturn(tableCounter);

        JdbcTableWriter writer =
                new JdbcTableWriter(tableId, schema, builder, metricGroup, executionCounter);
        JdbcRowData row = mock(JdbcRowData.class);
        when(row.getTableId()).thenReturn(tableId);
        when(row.hasPrimaryKey()).thenReturn(true);

        writer.write(row);
        verify(executionCounter, never()).inc(anyLong());
        verify(tableCounter, never()).inc(anyLong());
        assertEquals(0L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));

        writer.flush();

        verify(outputFormat).flush();
        verify(executionCounter).inc(1L);
        verify(tableCounter).inc(1L);
        assertEquals(1L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
    }


    @Test
    void doesNotCountRecordsWhenFlushFails() throws Exception {
        TableId tableId = TableId.tableId("orders");
        Schema schema = mock(Schema.class);
        JdbcOutputFormatBuilder builder = mock(JdbcOutputFormatBuilder.class);
        RichJdbcOutputFormat outputFormat = mock(RichJdbcOutputFormat.class);
        MetricGroup metricGroup = mock(MetricGroup.class);
        MetricGroup tableMetricGroup = mock(MetricGroup.class);
        Counter tableCounter = mock(Counter.class);
        Counter executionCounter = mock(Counter.class);
        when(builder.build(tableId, schema)).thenReturn(outputFormat);
        configureMetricVariables(metricGroup);
        when(metricGroup.addGroup(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(tableMetricGroup);
        when(tableMetricGroup.addGroup(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(tableMetricGroup);
        when(tableMetricGroup.counter("numCommittedRecords")).thenReturn(tableCounter);
        doThrow(new IOException("commit failed")).when(outputFormat).flush();

        JdbcTableWriter writer =
                new JdbcTableWriter(tableId, schema, builder, metricGroup, executionCounter);
        JdbcRowData row = mock(JdbcRowData.class);
        when(row.getTableId()).thenReturn(tableId);
        when(row.hasPrimaryKey()).thenReturn(true);
        writer.write(row);

        assertThrows(IOException.class, writer::flush);

        verify(executionCounter, never()).inc(anyLong());
        verify(tableCounter, never()).inc(anyLong());
        assertEquals(0L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
    }

    @Test
    void appendOnlyRecordsAreCountedAfterTheirImmediateFlush() throws Exception {
        TableId tableId = TableId.tableId("orders");
        Schema schema = mock(Schema.class);
        JdbcOutputFormatBuilder builder = mock(JdbcOutputFormatBuilder.class);
        RichJdbcOutputFormat outputFormat = mock(RichJdbcOutputFormat.class);
        MetricGroup metricGroup = mock(MetricGroup.class);
        Counter counter = mock(Counter.class);
        when(builder.build(tableId, schema)).thenReturn(outputFormat);
        configureMetricVariables(metricGroup);
        when(metricGroup.addGroup(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(metricGroup);
        when(metricGroup.counter("numCommittedRecords")).thenReturn(counter);

        JdbcTableWriter writer = new JdbcTableWriter(tableId, schema, builder, metricGroup, null);
        JdbcRowData row = mock(JdbcRowData.class);
        when(row.getTableId()).thenReturn(tableId);
        when(row.hasPrimaryKey()).thenReturn(false);

        writer.write(row);

        verify(outputFormat).flush();
        verify(counter).inc(1L);
        assertEquals(1L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
    }
}
