package org.apache.flink.cdc.connectors.doris.sink;

import org.apache.flink.api.common.eventtime.Watermark;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.SchemaChangeEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Adds table-level committed-row metrics after the Doris batch writer flushes successfully. */
final class DorisBatchMetricsSinkWriter<IN> implements SinkWriter<IN> {

    private static final String COMMITTED_RECORDS = "numCommittedRecords";

    private final SinkWriter<IN> delegate;
    private final MetricGroup metricGroup;
    private final Counter executionCommittedRecords;
    private final Map<TableId, Counter> tableCommittedRecords = new LinkedHashMap<>();
    private final Map<TableId, Long> pendingRows = new LinkedHashMap<>();

    DorisBatchMetricsSinkWriter(SinkWriter<IN> delegate, MetricGroup metricGroup) {
        this.delegate = delegate;
        this.metricGroup = metricGroup;
        this.executionCommittedRecords =
                metricGroup == null ? null : metricGroup.counter(COMMITTED_RECORDS);
    }

    @Override
    public void write(IN element, Context context) throws IOException, InterruptedException {
        delegate.write(element, context);
        if (executionCommittedRecords == null || !(element instanceof Event)) {
            return;
        }

        Event event = (Event) element;
        TableId tableId = null;
        if (event instanceof DataChangeEvent) {
            tableId = ((DataChangeEvent) event).tableId();
            pendingRows.merge(tableId, 1L, Long::sum);
        } else if (event instanceof SchemaChangeEvent) {
            tableId = ((SchemaChangeEvent) event).tableId();
        }
        if (tableId != null) {
            tableCommittedRecords.computeIfAbsent(tableId, this::registerTableCounter);
        }
    }

    @Override
    public void flush(boolean endOfInput) throws IOException, InterruptedException {
        delegate.flush(endOfInput);
        if (executionCommittedRecords == null || pendingRows.isEmpty()) {
            return;
        }

        long committedRows = 0L;
        for (Map.Entry<TableId, Long> entry : pendingRows.entrySet()) {
            Counter tableCounter = tableCommittedRecords.get(entry.getKey());
            if (tableCounter != null) {
                tableCounter.inc(entry.getValue());
                committedRows += entry.getValue();
            }
        }
        if (committedRows > 0L) {
            executionCommittedRecords.inc(committedRows);
        }
        pendingRows.clear();
    }

    @Override
    public void writeWatermark(Watermark watermark) throws IOException, InterruptedException {
        delegate.writeWatermark(watermark);
    }

    @Override
    public void close() throws Exception {
        delegate.close();
    }

    private Counter registerTableCounter(TableId tableId) {
        return metricGroup
                .addGroup("namespace", metricGroupValue(tableId.getNamespace()))
                .addGroup("schema", metricGroupValue(tableId.getSchemaName()))
                .addGroup("table", metricGroupValue(tableId.getTableName()))
                .counter(COMMITTED_RECORDS);
    }

    private static String metricGroupValue(String value) {
        return value == null ? "" : value;
    }
}
