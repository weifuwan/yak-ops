package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import io.yak.ops.common.logging.TaskLogRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncTaskMetrics;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.connectors.jdbc.internal.JdbcOutputFormatBuilder;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.output.RichJdbcOutputFormat;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

import static org.apache.flink.util.Preconditions.checkArgument;
import static org.apache.flink.util.Preconditions.checkNotNull;

/** Owns the JDBC output format and statements for exactly one physical target table. */
public class JdbcTableWriter implements AutoCloseable {
    // Counts CDC input records whose table flush succeeded, not distinct target rows.
    private static final String COMMITTED_RECORDS = "numCommittedRecords";

    private final TableId tableId;
    private final RichJdbcOutputFormat outputFormat;
    private final Counter executionCommittedRecords;
    private final Counter tableCommittedRecords;
    private final LongAdder executionRegistryCounter;
    private final LongAdder tableRegistryCounter;
    private long pendingRecords;

    public JdbcTableWriter(
            TableId tableId,
            Schema schema,
            JdbcOutputFormatBuilder outputFormatBuilder,
            MetricGroup parentMetricGroup,
            Counter executionCommittedRecords)
            throws IOException {
        this.tableId = checkNotNull(tableId);
        checkNotNull(schema);
        this.outputFormat = checkNotNull(outputFormatBuilder).build(tableId, schema);
        this.executionCommittedRecords = executionCommittedRecords;
        Map<String, String> metricVariables = parentMetricGroup == null
                ? Collections.emptyMap()
                : parentMetricGroup.getAllVariables();
        DataSyncTaskMetrics executionMetrics = DataSyncExecutionMetricsRegistry.registerSink(
                TaskLogRegistry.jobIdFromMetricVariables(metricVariables), metricVariables);
        this.executionRegistryCounter = executionMetrics.counter(COMMITTED_RECORDS);
        this.tableRegistryCounter = executionMetrics.tableCounter(
                COMMITTED_RECORDS,
                tableId.getNamespace(),
                tableId.getSchemaName(),
                tableId.getTableName());
        this.tableCommittedRecords =
                parentMetricGroup == null
                        ? null
                        : parentMetricGroup
                                .addGroup(
                                        "namespace",
                                        StringUtils.defaultString(tableId.getNamespace()))
                                .addGroup(
                                        "schema",
                                        StringUtils.defaultString(tableId.getSchemaName()))
                                .addGroup("table", tableId.getTableName())
                                .counter(COMMITTED_RECORDS);
    }

    public void write(JdbcRowData rowData) throws IOException {
        checkArgument(tableId.equals(rowData.getTableId()), "JDBC table writer received wrong table");
        outputFormat.writeRecord(rowData);
        pendingRecords++;
        if (!rowData.hasPrimaryKey()) {
            flush();
        }
    }

    /** Flushes buffered rows and advances committed counters only after JDBC confirms success. */
    public void flush() throws IOException {
        outputFormat.flush();
        if (pendingRecords > 0) {
            executionRegistryCounter.add(pendingRecords);
            tableRegistryCounter.add(pendingRecords);
            if (executionCommittedRecords != null) {
                executionCommittedRecords.inc(pendingRecords);
            }
            if (tableCommittedRecords != null) {
                tableCommittedRecords.inc(pendingRecords);
            }
            pendingRecords = 0;
        }
    }

    @Override
    public void close() {
        outputFormat.close();
    }
}
