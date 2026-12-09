package org.apache.flink.cdc.connectors.doris.sink;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncTaskMetrics;

import org.apache.commons.lang3.StringUtils;
import org.apache.flink.api.common.eventtime.Watermark;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.SchemaChangeEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Adds table-level committed-row metrics after the Doris batch writer flushes successfully. */
final class DorisBatchMetricsSinkWriter<IN> implements SinkWriter<IN> {

    private static final Logger LOG = LoggerFactory.getLogger(DorisBatchMetricsSinkWriter.class);

    private static final String COMMITTED_RECORDS = "numCommittedRecords";

    private final SinkWriter<IN> delegate;
    private final MetricGroup metricGroup;
    private final DataSyncTaskMetrics executionMetrics;
    private final LongAdder executionRegistryCounter;
    private final Counter executionCommittedRecords;
    private final Map<TableId, Counter> tableCommittedRecords = new LinkedHashMap<>();
    private final Map<TableId, LongAdder> tableRegistryCounters = new LinkedHashMap<>();
    private final Map<TableId, Long> pendingRows = new LinkedHashMap<>();
    private final AtomicLong dataChangeEvents = new AtomicLong();
    private final AtomicLong nonEventElements = new AtomicLong();
    private final AtomicLong totalCommittedRows = new AtomicLong();

    DorisBatchMetricsSinkWriter(SinkWriter<IN> delegate, MetricGroup metricGroup, String jobId) {
        this.delegate = delegate;
        this.metricGroup = metricGroup;
        Map<String, String> metricVariables =
                metricGroup == null ? Collections.emptyMap() : metricGroup.getAllVariables();
        this.executionMetrics = DataSyncExecutionMetricsRegistry.registerSink(jobId, metricVariables);
        this.executionRegistryCounter = executionMetrics.counter(COMMITTED_RECORDS);
        this.executionCommittedRecords =
                metricGroup == null ? null : metricGroup.counter(COMMITTED_RECORDS);
        if (metricGroup == null) {
            LOG.warn("Doris batch metrics writer created without a Flink metric group");
        } else {
            LOG.info("Doris batch metrics writer initialized, metricGroup={}", metricGroup);
        }
    }

    @Override
    public void write(IN element, Context context) throws IOException, InterruptedException {
        delegate.write(element, context);
        if (!(element instanceof Event)) {
            long count = nonEventElements.incrementAndGet();
            if (count == 1L || count % 1_000L == 0L) {
                LOG.warn(
                        "Doris batch sink received a non-CDC element, elementType={}, count={}, metricsEnabled={}",
                        element == null ? null : element.getClass().getName(),
                        count,
                        executionCommittedRecords != null || executionMetrics.isEnabled());
            }
            return;
        }
        Event event = (Event) element;
        if (event instanceof DataChangeEvent) {
            TableId tableId = ((DataChangeEvent) event).tableId();
            if (tableId == null) {
                LOG.warn("Doris batch sink received a data change event without a table id");
                return;
            }
            long tablePending = pendingRows.merge(tableId, 1L, Long::sum);
            long total = dataChangeEvents.incrementAndGet();
            tableRegistryCounters.computeIfAbsent(tableId, this::registerRegistryTableCounter);
            if (metricGroup != null) {
                tableCommittedRecords.computeIfAbsent(tableId, this::registerTableCounter);
            }
            if (total == 1L || total % 1_000L == 0L) {
                LOG.info(
                        "Doris batch sink received CDC row, tableId={}, totalDataChangeEvents={}, pendingRowsForTable={}",
                        tableId,
                        total,
                        tablePending);
            }
        } else if (event instanceof SchemaChangeEvent) {
            TableId tableId = ((SchemaChangeEvent) event).tableId();
            if (tableId != null) {
                tableRegistryCounters.computeIfAbsent(tableId, this::registerRegistryTableCounter);
                if (metricGroup != null) {
                    tableCommittedRecords.computeIfAbsent(tableId, this::registerTableCounter);
                }
            }
            LOG.info("Doris batch sink received schema event, eventType={}, tableId={}",
                    event.getClass().getSimpleName(), tableId);
        } else {
            LOG.debug("Doris batch sink received unsupported CDC event type={}",
                    event.getClass().getName());
        }
    }

    @Override
    public void flush(boolean endOfInput) throws IOException, InterruptedException {
        long pendingBeforeFlush = pendingRows.values().stream().mapToLong(Long::longValue).sum();
        LOG.info(
                "Doris batch sink flush started, endOfInput={}, pendingRows={}, totalDataChangeEvents={}",
                endOfInput,
                pendingRows,
                dataChangeEvents.get());
        try {
            delegate.flush(endOfInput);
        } catch (IOException | InterruptedException exception) {
            LOG.error(
                    "Doris batch sink flush failed, endOfInput={}, pendingRows={}, totalDataChangeEvents={}",
                    endOfInput,
                    pendingRows,
                    dataChangeEvents.get(),
                    exception);
            throw exception;
        }

        long committedRows = 0L;
        for (Map.Entry<TableId, Long> entry : pendingRows.entrySet()) {
            TableId tableId = entry.getKey();
            long rows = entry.getValue();
            Counter tableCounter = tableCommittedRecords.get(tableId);
            if (tableCounter != null) {
                tableCounter.inc(rows);
            }
            LongAdder registryTableCounter = tableRegistryCounters.get(tableId);
            if (registryTableCounter != null) {
                registryTableCounter.add(rows);
            }
            committedRows += rows;
        }
        if (committedRows > 0L) {
            executionRegistryCounter.add(committedRows);
            if (executionCommittedRecords != null) {
                executionCommittedRecords.inc(committedRows);
            }
        }
        pendingRows.clear();
        long totalCommitted = totalCommittedRows.addAndGet(committedRows);
        LOG.info(
                "Doris batch sink flush succeeded, endOfInput={}, pendingRowsBeforeFlush={}, committedRows={}, totalCommittedRows={}, totalDataChangeEvents={}, metricsEnabled={}",
                endOfInput,
                pendingBeforeFlush,
                committedRows,
                totalCommitted,
                dataChangeEvents.get(),
                executionCommittedRecords != null || executionMetrics.isEnabled());
    }

    @Override
    public void writeWatermark(Watermark watermark) throws IOException, InterruptedException {
        delegate.writeWatermark(watermark);
    }

    @Override
    public void close() throws Exception {
        long pending = pendingRows.values().stream().mapToLong(Long::longValue).sum();
        LOG.info(
                "Closing Doris batch metrics writer, pendingRows={}, totalDataChangeEvents={}, totalCommittedRows={}",
                pendingRows,
                dataChangeEvents.get(),
                totalCommittedRows.get());
        try {
            delegate.close();
            if (pending > 0L) {
                LOG.warn(
                        "Doris batch metrics writer closed with rows not counted by a successful wrapper flush, pendingRows={}, pendingTotal={}",
                        pendingRows,
                        pending);
            } else {
                LOG.info(
                        "Doris batch metrics writer closed, totalDataChangeEvents={}, totalCommittedRows={}",
                        dataChangeEvents.get(),
                        totalCommittedRows.get());
            }
        } catch (Exception exception) {
            LOG.error("Doris batch metrics writer close failed, pendingRows={}", pendingRows, exception);
            throw exception;
        }
    }

    private LongAdder registerRegistryTableCounter(TableId tableId) {
        return executionMetrics.tableCounter(
                COMMITTED_RECORDS,
                tableId.getNamespace(),
                tableId.getSchemaName(),
                tableId.getTableName());
    }

    private Counter registerTableCounter(TableId tableId) {
        return metricGroup
                .addGroup("namespace", StringUtils.defaultString(tableId.getNamespace()))
                .addGroup("schema", StringUtils.defaultString(tableId.getSchemaName()))
                .addGroup("table", StringUtils.defaultString(tableId.getTableName()))
                .counter(COMMITTED_RECORDS);
    }

}
