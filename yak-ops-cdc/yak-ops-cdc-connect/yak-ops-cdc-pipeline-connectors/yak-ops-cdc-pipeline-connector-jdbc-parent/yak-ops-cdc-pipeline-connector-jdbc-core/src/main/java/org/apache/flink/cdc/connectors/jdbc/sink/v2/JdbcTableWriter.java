package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.connectors.jdbc.internal.JdbcOutputFormatBuilder;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.output.RichJdbcOutputFormat;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;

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
    private final String jobId;
    private final Map<String, String> metricVariables;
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
        this.metricVariables = parentMetricGroup == null
                ? Collections.emptyMap()
                : parentMetricGroup.getAllVariables();
        this.jobId = resolveJobId(metricVariables);
        DataSyncExecutionMetricsRegistry.registerSink(jobId);
        this.tableCommittedRecords =
                parentMetricGroup == null
                        ? null
                        : parentMetricGroup
                                .addGroup(
                                        "namespace",
                                        tableId.getNamespace() == null ? "" : tableId.getNamespace())
                                .addGroup(
                                        "schema",
                                        tableId.getSchemaName() == null ? "" : tableId.getSchemaName())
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
            DataSyncExecutionMetricsRegistry.recordSinkCommittedRows(
                    jobId,
                    metricVariables,
                    tableId.getNamespace(),
                    tableId.getSchemaName(),
                    tableId.getTableName(),
                    pendingRecords);
            if (executionCommittedRecords != null) {
                executionCommittedRecords.inc(pendingRecords);
            }
            if (tableCommittedRecords != null) {
                tableCommittedRecords.inc(pendingRecords);
            }
            pendingRecords = 0;
        }
    }

    private static String resolveJobId(Map<String, String> variables) {
        if (variables == null) {
            return null;
        }
        String jobId = variables.get("<job_id>");
        return jobId == null || jobId.trim().isEmpty() ? variables.get("job_id") : jobId;
    }

    @Override
    public void close() {
        outputFormat.close();
    }
}
