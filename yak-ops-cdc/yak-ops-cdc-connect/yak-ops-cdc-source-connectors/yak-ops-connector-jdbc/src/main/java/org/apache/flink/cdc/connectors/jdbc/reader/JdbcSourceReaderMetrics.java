package org.apache.flink.cdc.connectors.jdbc.reader;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.common.logging.TaskLogRegistry;
import io.yak.ops.common.metrics.DataSyncTaskMetrics;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Counts emitted JDBC rows in both Flink metrics and the batch execution registry. */
public final class JdbcSourceReaderMetrics {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcSourceReaderMetrics.class);

    private static final String SNAPSHOT_RECORDS = "numSnapshotRecords";

    private final MetricGroup metricGroup;
    private final DataSyncTaskMetrics executionMetrics;
    private final Counter snapshotRecords;
    private final Map<TableId, Counter> tableCounters = new ConcurrentHashMap<>();
    private final LongAdder totalReadRecords;
    private final Map<TableId, LongAdder> tableReadRecords = new ConcurrentHashMap<>();

    public JdbcSourceReaderMetrics(MetricGroup metricGroup) {
        this.metricGroup = metricGroup;
        Map<String, String> variables = metricGroup.getAllVariables();
        String jobId = TaskLogRegistry.jobIdFromMetricVariables(variables);
        this.executionMetrics = DataSyncExecutionMetricsRegistry.registerSource(jobId, variables);
        this.totalReadRecords = executionMetrics.counter(SNAPSHOT_RECORDS);
        this.snapshotRecords = metricGroup.counter(SNAPSHOT_RECORDS);
        LOG.info("JDBC source execution metrics registered, jobId={}, enabled={}",
                jobId, executionMetrics.isEnabled());
    }

    public void registerTable(TableId tableId) {
        if (tableId != null) {
            tableCounters.computeIfAbsent(tableId, this::createTableCounter);
            tableReadRecords.computeIfAbsent(tableId, this::createExecutionTableCounter);
            LOG.info("JDBC source table metric registered, tableId={}", tableId);
        }
    }

    public void recordRead(TableId tableId) {
        snapshotRecords.inc();
        totalReadRecords.increment();
        long total = totalReadRecords.sum();
        Long tableTotal = null;
        if (tableId != null) {
            tableCounters.computeIfAbsent(tableId, this::createTableCounter).inc();
            LongAdder counter = tableReadRecords.computeIfAbsent(
                    tableId, this::createExecutionTableCounter);
            counter.increment();
            tableTotal = counter.sum();
        }
        if (total == 1L || total % 1_000L == 0L) {
            LOG.info(
                    "JDBC source row emitted, tableId={}, tableReadRecords={}, totalReadRecords={}",
                    tableId,
                    tableTotal,
                    total);
        }
    }

    public void logSummary() {
        Map<String, Long> tableCounts = new LinkedHashMap<>();
        tableReadRecords.forEach((tableId, count) -> tableCounts.put(
                String.valueOf(tableId), count.sum()));
        LOG.info(
                "JDBC source reader metrics summary, totalReadRecords={}, tableReadRecords={}",
                totalReadRecords.sum(),
                tableCounts);
    }

    private Counter createTableCounter(TableId tableId) {
        MetricGroup tableGroup = metricGroup
                .addGroup("namespace", value(tableId.getNamespace()))
                .addGroup("schema", value(tableId.getSchemaName()))
                .addGroup("table", value(tableId.getTableName()));
        return tableGroup.counter(SNAPSHOT_RECORDS);
    }

    private LongAdder createExecutionTableCounter(TableId tableId) {
        return executionMetrics.tableCounter(
                SNAPSHOT_RECORDS,
                tableId.getNamespace(),
                tableId.getSchemaName(),
                tableId.getTableName());
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }
}
