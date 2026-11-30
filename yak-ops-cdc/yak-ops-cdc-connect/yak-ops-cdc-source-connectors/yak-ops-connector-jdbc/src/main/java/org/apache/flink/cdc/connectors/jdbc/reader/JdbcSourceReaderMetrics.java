package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Reader-side JDBC snapshot record counters exposed through Flink REST metrics. */
public final class JdbcSourceReaderMetrics {

    private final MetricGroup metricGroup;
    private final Counter snapshotRecords;
    private final Map<TableId, Counter> tableCounters = new ConcurrentHashMap<>();

    public JdbcSourceReaderMetrics(MetricGroup metricGroup) {
        this.metricGroup = metricGroup;
        this.snapshotRecords = metricGroup.counter("numSnapshotRecords");
    }

    public void registerTable(TableId tableId) {
        if (tableId != null) {
            tableCounters.computeIfAbsent(tableId, this::createTableCounter);
        }
    }

    public void recordRead(TableId tableId) {
        snapshotRecords.inc();
        if (tableId != null) {
            tableCounters.computeIfAbsent(tableId, this::createTableCounter).inc();
        }
    }

    private Counter createTableCounter(TableId tableId) {
        MetricGroup tableGroup = metricGroup
                .addGroup("namespace", value(tableId.getNamespace()))
                .addGroup("schema", value(tableId.getSchemaName()))
                .addGroup("table", value(tableId.getTableName()));
        return tableGroup.counter("numSnapshotRecords");
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }
}
