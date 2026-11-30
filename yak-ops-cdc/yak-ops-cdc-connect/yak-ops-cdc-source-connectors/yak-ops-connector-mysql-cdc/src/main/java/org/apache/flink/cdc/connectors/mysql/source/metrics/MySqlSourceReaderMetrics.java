package org.apache.flink.cdc.connectors.mysql.source.metrics;

import org.apache.flink.cdc.connectors.base.source.metrics.AbstractSourceReaderMetrics;
import org.apache.flink.cdc.connectors.mysql.source.utils.RecordUtils;
import org.apache.flink.metrics.MetricGroup;

import io.debezium.relational.TableId;
import org.apache.kafka.connect.source.SourceRecord;

/** MySQL-specific record classification for the shared CDC source-reader metrics. */
public class MySqlSourceReaderMetrics extends AbstractSourceReaderMetrics {

    public MySqlSourceReaderMetrics(MetricGroup metricGroup) {
        super(metricGroup);
    }

    /** Metrics are registered by the shared implementation during construction. */
    @Deprecated
    public void registerMetrics() {
        // Kept for source compatibility with existing internal call sites.
    }

    @Override
    protected boolean isDataChangeRecord(SourceRecord record) {
        return RecordUtils.isDataChangeRecord(record);
    }

    @Override
    protected boolean isSchemaChangeEvent(SourceRecord record) {
        return RecordUtils.isSchemaChangeEvent(record);
    }

    @Override
    protected TableId getTableId(SourceRecord record) {
        return RecordUtils.getTableId(record);
    }
}
