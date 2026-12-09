package org.apache.flink.cdc.connectors.base.source.metrics;

import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.Gauge;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.metrics.groups.SourceReaderMetricGroup;
import org.apache.flink.runtime.metrics.MetricNames;
import org.apache.flink.util.clock.SystemClock;

import io.yak.ops.common.logging.TaskLogRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.yak.ops.cdc.common.metrics.DataSyncTaskMetrics;
import io.debezium.data.Envelope;
import io.debezium.relational.TableId;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.connect.source.SourceRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;

/** Shared implementation of CDC source-reader counters and lag gauges. */
public abstract class AbstractSourceReaderMetrics implements SourceReaderMetrics {

    private static final Logger LOG = LoggerFactory.getLogger(AbstractSourceReaderMetrics.class);

    public static final String NAMESPACE_GROUP_KEY = "namespace";
    public static final String SCHEMA_GROUP_KEY = "schema";
    public static final String TABLE_GROUP_KEY = "table";
    public static final String NUM_SNAPSHOT_RECORDS = "numSnapshotRecords";
    public static final String NUM_INSERT_DML_RECORDS = "numInsertDMLRecords";
    public static final String NUM_UPDATE_DML_RECORDS = "numUpdateDMLRecords";
    public static final String NUM_DELETE_DML_RECORDS = "numDeleteDMLRecords";
    public static final String NUM_DDL_RECORDS = "numDDLRecords";
    public static final String CURRENT_EVENT_TIME_LAG = "currentEventTimeLag";
    public static final String NUM_RECORDS_IN_ERRORS = "numRecordsInErrors";

    private final MetricGroup metricGroup;
    private final DataSyncTaskMetrics executionMetrics;
    private final LongAdder executionSnapshotCounter;
    private final LongAdder executionInsertCounter;
    private final LongAdder executionUpdateCounter;
    private final LongAdder executionDeleteCounter;
    private final LongAdder executionSchemaChangeCounter;
    private final LongAdder executionErrorCounter;
    private final Counter snapshotCounter;
    private final Counter insertCounter;
    private final Counter updateCounter;
    private final Counter deleteCounter;
    private final Counter schemaChangeCounter;
    private final Counter numRecordsInErrorsCounter;
    private final Map<TableId, TableMetrics> tableMetricsMap = new ConcurrentHashMap<>();
    private final AtomicReference<SourceOffset> sourceOffset = new AtomicReference<>();

    private volatile long fetchDelay = UNDEFINED;
    private volatile long lastReceivedEventTime = UNDEFINED;

    protected AbstractSourceReaderMetrics(MetricGroup metricGroup) {
        this.metricGroup = metricGroup;
        Map<String, String> metricVariables = metricGroup.getAllVariables();
        this.executionMetrics = DataSyncExecutionMetricsRegistry.registerSource(
                TaskLogRegistry.jobIdFromMetricVariables(metricVariables), metricVariables);
        this.executionSnapshotCounter = executionMetrics.counter(NUM_SNAPSHOT_RECORDS);
        this.executionInsertCounter = executionMetrics.counter(NUM_INSERT_DML_RECORDS);
        this.executionUpdateCounter = executionMetrics.counter(NUM_UPDATE_DML_RECORDS);
        this.executionDeleteCounter = executionMetrics.counter(NUM_DELETE_DML_RECORDS);
        this.executionSchemaChangeCounter = executionMetrics.counter(NUM_DDL_RECORDS);
        this.executionErrorCounter = executionMetrics.counter(NUM_RECORDS_IN_ERRORS);
        this.numRecordsInErrorsCounter =
                metricGroup instanceof SourceReaderMetricGroup
                        ? ((SourceReaderMetricGroup) metricGroup).getNumRecordsInErrorsCounter()
                        : metricGroup.counter(NUM_RECORDS_IN_ERRORS);

        metricGroup.gauge(
                MetricNames.CURRENT_FETCH_EVENT_TIME_LAG, (Gauge<Long>) this::getFetchDelay);
        metricGroup.gauge(CURRENT_EVENT_TIME_LAG, this::getCurrentEventTimeLag);
        metricGroup.gauge("yakOpsSourceOffset", (Gauge<String>) this::getSourceOffsetMetricValue);

        snapshotCounter = metricGroup.counter(NUM_SNAPSHOT_RECORDS);
        insertCounter = metricGroup.counter(NUM_INSERT_DML_RECORDS);
        updateCounter = metricGroup.counter(NUM_UPDATE_DML_RECORDS);
        deleteCounter = metricGroup.counter(NUM_DELETE_DML_RECORDS);
        schemaChangeCounter = metricGroup.counter(NUM_DDL_RECORDS);
    }

    protected abstract boolean isDataChangeRecord(SourceRecord record);
    protected abstract boolean isSchemaChangeEvent(SourceRecord record);
    protected abstract TableId getTableId(SourceRecord record);

    @Override
    public long getFetchDelay() {
        return fetchDelay;
    }

    @Override
    public void recordFetchDelay(long fetchDelay) {
        this.fetchDelay = fetchDelay;
    }

    @Override
    public void addNumRecordsInErrors(long delta) {
        numRecordsInErrorsCounter.inc(delta);
        executionErrorCounter.add(delta);
    }

    @Override
    public void updateLastReceivedEventTime(Long eventTimestamp) {
        if (eventTimestamp != null && eventTimestamp > 0L) {
            lastReceivedEventTime = eventTimestamp;
        }
    }

    @Override
    public void updateSourceOffset(SourceOffset offset) {
        if (offset != null && StringUtils.isNotBlank(offset.getPositionValue())) {
            sourceOffset.set(offset);
        }
    }

    private String getSourceOffsetMetricValue() {
        SourceOffset current = sourceOffset.get();
        return current == null ? "" : current.toMetricValue();
    }

    @Override
    public void markRecord() {
        if (!(metricGroup instanceof SourceReaderMetricGroup)) {
            return;
        }
        try {
            ((SourceReaderMetricGroup) metricGroup)
                    .getIOMetricGroup()
                    .getNumRecordsInCounter()
                    .inc();
        } catch (Exception exception) {
            LOG.warn("Failed to update record counters.", exception);
        }
    }

    @Override
    public void updateRecordCounters(SourceRecord record) {
        catchAndWarnLogAllExceptions(
                () -> {
                    if (isDataChangeRecord(record)) {
                        recordDataChange(resolveTableId(record), Envelope.operationFor(record));
                    } else if (isSchemaChangeEvent(record)) {
                        recordSchemaChange(resolveTableId(record));
                    }
                });
    }

    @Override
    public void recordDataChange(TableId tableId, Envelope.Operation operation) {
        if (operation == null) {
            return;
        }
        switch (operation) {
            case READ:
                snapshotCounter.inc();
                executionSnapshotCounter.increment();
                if (tableId != null) {
                    TableMetrics tableMetrics = getTableMetrics(tableId);
                    tableMetrics.snapshotCounter.inc();
                    tableMetrics.executionSnapshotCounter.increment();
                }
                break;
            case CREATE:
                insertCounter.inc();
                executionInsertCounter.increment();
                if (tableId != null) {
                    TableMetrics tableMetrics = getTableMetrics(tableId);
                    tableMetrics.insertCounter.inc();
                    tableMetrics.executionInsertCounter.increment();
                }
                break;
            case UPDATE:
                updateCounter.inc();
                executionUpdateCounter.increment();
                if (tableId != null) {
                    TableMetrics tableMetrics = getTableMetrics(tableId);
                    tableMetrics.updateCounter.inc();
                    tableMetrics.executionUpdateCounter.increment();
                }
                break;
            case DELETE:
                deleteCounter.inc();
                executionDeleteCounter.increment();
                if (tableId != null) {
                    TableMetrics tableMetrics = getTableMetrics(tableId);
                    tableMetrics.deleteCounter.inc();
                    tableMetrics.executionDeleteCounter.increment();
                }
                break;
            default:
                // Truncate and message operations are not row-level DML counters.
                break;
        }
    }

    @Override
    public void recordSchemaChange(TableId tableId) {
        schemaChangeCounter.inc();
        executionSchemaChangeCounter.increment();
        if (tableId != null) {
            TableMetrics tableMetrics = getTableMetrics(tableId);
            tableMetrics.schemaChangeCounter.inc();
            tableMetrics.executionSchemaChangeCounter.increment();
        }
    }

    private TableId resolveTableId(SourceRecord record) {
        try {
            return getTableId(record);
        } catch (Exception exception) {
            LOG.warn("Unable to resolve source table for CDC metrics", exception);
            return null;
        }
    }

    private TableMetrics getTableMetrics(TableId tableId) {
        return tableMetricsMap.computeIfAbsent(
                tableId,
                id -> new TableMetrics(
                        id.catalog(), id.schema(), id.table(), metricGroup, executionMetrics));
    }

    private void catchAndWarnLogAllExceptions(Runnable runnable) {
        try {
            runnable.run();
        } catch (Exception exception) {
            LOG.warn("Failed to update CDC source metrics", exception);
        }
    }

    private long getCurrentEventTimeLag() {
        if (lastReceivedEventTime == UNDEFINED) {
            return UNDEFINED;
        }
        return SystemClock.getInstance().absoluteTimeMillis() - lastReceivedEventTime;
    }

    private static class TableMetrics {

        private final Counter snapshotCounter;
        private final Counter insertCounter;
        private final Counter updateCounter;
        private final Counter deleteCounter;
        private final Counter schemaChangeCounter;
        private final LongAdder executionSnapshotCounter;
        private final LongAdder executionInsertCounter;
        private final LongAdder executionUpdateCounter;
        private final LongAdder executionDeleteCounter;
        private final LongAdder executionSchemaChangeCounter;

        private TableMetrics(
                String namespace,
                String schema,
                String table,
                MetricGroup parentGroup,
                DataSyncTaskMetrics executionMetrics) {
            MetricGroup tableGroup =
                    parentGroup
                            .addGroup(NAMESPACE_GROUP_KEY, processNull(namespace))
                            .addGroup(SCHEMA_GROUP_KEY, processNull(schema))
                            .addGroup(TABLE_GROUP_KEY, processNull(table));
            snapshotCounter = tableGroup.counter(NUM_SNAPSHOT_RECORDS);
            insertCounter = tableGroup.counter(NUM_INSERT_DML_RECORDS);
            updateCounter = tableGroup.counter(NUM_UPDATE_DML_RECORDS);
            deleteCounter = tableGroup.counter(NUM_DELETE_DML_RECORDS);
            schemaChangeCounter = tableGroup.counter(NUM_DDL_RECORDS);
            executionSnapshotCounter = executionMetrics.tableCounter(
                    NUM_SNAPSHOT_RECORDS, namespace, schema, table);
            executionInsertCounter = executionMetrics.tableCounter(
                    NUM_INSERT_DML_RECORDS, namespace, schema, table);
            executionUpdateCounter = executionMetrics.tableCounter(
                    NUM_UPDATE_DML_RECORDS, namespace, schema, table);
            executionDeleteCounter = executionMetrics.tableCounter(
                    NUM_DELETE_DML_RECORDS, namespace, schema, table);
            executionSchemaChangeCounter = executionMetrics.tableCounter(
                    NUM_DDL_RECORDS, namespace, schema, table);
        }

        private static String processNull(String value) {
            return StringUtils.isBlank(value) ? "" : value;
        }
    }
}
