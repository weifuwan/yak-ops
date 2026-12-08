package org.apache.flink.cdc.connectors.base.source.metrics;

import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.Gauge;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.metrics.groups.SourceReaderMetricGroup;
import org.apache.flink.runtime.metrics.MetricNames;
import org.apache.flink.util.clock.SystemClock;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import io.debezium.data.Envelope;
import io.debezium.relational.TableId;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.connect.source.SourceRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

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
    private final String jobId;
    private final Map<String, String> metricVariables;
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
        this.metricVariables = metricGroup.getAllVariables();
        String metricJobId = metricVariables == null ? null : metricVariables.get("<job_id>");
        this.jobId = StringUtils.isNotBlank(metricJobId)
                ? metricJobId
                : metricVariables == null ? null : metricVariables.get("job_id");
        DataSyncExecutionMetricsRegistry.registerSource(jobId);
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
        DataSyncExecutionMetricsRegistry.recordSourceMetric(
                jobId, metricVariables, null, null, null, NUM_RECORDS_IN_ERRORS, delta);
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
                recordExecutionMetric(tableId, NUM_SNAPSHOT_RECORDS);
                if (tableId != null) {
                    getTableMetrics(tableId).markSnapshotRecord();
                }
                break;
            case CREATE:
                insertCounter.inc();
                recordExecutionMetric(tableId, NUM_INSERT_DML_RECORDS);
                if (tableId != null) {
                    getTableMetrics(tableId).markInsertRecord();
                }
                break;
            case UPDATE:
                updateCounter.inc();
                recordExecutionMetric(tableId, NUM_UPDATE_DML_RECORDS);
                if (tableId != null) {
                    getTableMetrics(tableId).markUpdateRecord();
                }
                break;
            case DELETE:
                deleteCounter.inc();
                recordExecutionMetric(tableId, NUM_DELETE_DML_RECORDS);
                if (tableId != null) {
                    getTableMetrics(tableId).markDeleteRecord();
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
        recordExecutionMetric(tableId, NUM_DDL_RECORDS);
        if (tableId != null) {
            getTableMetrics(tableId).markSchemaChangeRecord();
        }
    }

    private void recordExecutionMetric(TableId tableId, String metricName) {
        DataSyncExecutionMetricsRegistry.recordSourceMetric(
                jobId,
                metricVariables,
                tableId == null ? null : tableId.catalog(),
                tableId == null ? null : tableId.schema(),
                tableId == null ? null : tableId.table(),
                metricName,
                1L);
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
                id -> new TableMetrics(id.catalog(), id.schema(), id.table(), metricGroup));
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

        private final Counter recordsCounter;
        private final Counter snapshotCounter;
        private final Counter insertCounter;
        private final Counter updateCounter;
        private final Counter deleteCounter;
        private final Counter schemaChangeCounter;

        private TableMetrics(
                String namespace, String schema, String table, MetricGroup parentGroup) {
            MetricGroup tableGroup =
                    parentGroup
                            .addGroup(NAMESPACE_GROUP_KEY, processNull(namespace))
                            .addGroup(SCHEMA_GROUP_KEY, processNull(schema))
                            .addGroup(TABLE_GROUP_KEY, processNull(table));
            recordsCounter = tableGroup.counter(MetricNames.IO_NUM_RECORDS_IN);
            snapshotCounter = tableGroup.counter(NUM_SNAPSHOT_RECORDS);
            insertCounter = tableGroup.counter(NUM_INSERT_DML_RECORDS);
            updateCounter = tableGroup.counter(NUM_UPDATE_DML_RECORDS);
            deleteCounter = tableGroup.counter(NUM_DELETE_DML_RECORDS);
            schemaChangeCounter = tableGroup.counter(NUM_DDL_RECORDS);
        }

        private void markSnapshotRecord() { snapshotCounter.inc(); }
        private void markInsertRecord() { insertCounter.inc(); }
        private void markUpdateRecord() { updateCounter.inc(); }
        private void markDeleteRecord() { deleteCounter.inc(); }
        private void markSchemaChangeRecord() { schemaChangeCounter.inc(); }

        private static String processNull(String value) {
            return StringUtils.isBlank(value) ? "" : value;
        }
    }
}
