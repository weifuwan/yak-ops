package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import lombok.extern.slf4j.Slf4j;

/** Reader-side JDBC snapshot record counters exposed through Flink REST metrics. */
@Slf4j
public final class JdbcSourceReaderMetrics {

    private final MetricGroup metricGroup;
    private final Counter snapshotRecords;
    private final Map<TableId, Counter> tableCounters = new ConcurrentHashMap<>();
    private final AtomicLong totalReadRecords = new AtomicLong();
    private final Map<TableId, AtomicLong> tableReadRecords = new ConcurrentHashMap<>();

    public JdbcSourceReaderMetrics(MetricGroup metricGroup) {
        this.metricGroup = metricGroup;
        this.snapshotRecords = metricGroup.counter("numSnapshotRecords");
    }

    public void registerTable(TableId tableId) {
        if (tableId != null) {
            tableCounters.computeIfAbsent(tableId, this::createTableCounter);
            log.info("JDBC source table metric registered, tableId={}", tableId);
        }
    }

    public void recordRead(TableId tableId) {
        snapshotRecords.inc();
        long total = totalReadRecords.incrementAndGet();
        Long tableTotal = null;
        if (tableId != null) {
            tableCounters.computeIfAbsent(tableId, this::createTableCounter).inc();
            tableTotal = tableReadRecords.computeIfAbsent(tableId, ignored -> new AtomicLong())
                    .incrementAndGet();
        }
        if (total == 1L || total % 1_000L == 0L) {
            log.info(
                    "JDBC source row emitted, tableId={}, tableReadRecords={}, totalReadRecords={}",
                    tableId,
                    tableTotal,
                    total);
        }
    }

    public void logSummary() {
        Map<String, Long> tableCounts = new LinkedHashMap<>();
        tableReadRecords.forEach((tableId, count) -> tableCounts.put(
                String.valueOf(tableId), count.get()));
        log.info(
                "JDBC source reader metrics summary, totalReadRecords={}, tableReadRecords={}",
                totalReadRecords.get(),
                tableCounts);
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
