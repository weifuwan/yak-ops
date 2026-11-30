package org.apache.flink.cdc.connectors.base.source.metrics;

import org.apache.flink.cdc.connectors.base.utils.SourceRecordUtils;
import org.apache.flink.metrics.MetricGroup;

import io.debezium.relational.TableId;
import org.apache.kafka.connect.source.SourceRecord;

/** Default CDC Base implementation of {@link SourceReaderMetrics}. */
public class DefaultSourceReaderMetrics extends AbstractSourceReaderMetrics {

    public DefaultSourceReaderMetrics(MetricGroup metricGroup) {
        super(metricGroup);
    }

    @Override
    protected boolean isDataChangeRecord(SourceRecord record) {
        return SourceRecordUtils.isDataChangeRecord(record);
    }

    @Override
    protected boolean isSchemaChangeEvent(SourceRecord record) {
        return SourceRecordUtils.isSchemaChangeEvent(record);
    }

    @Override
    protected TableId getTableId(SourceRecord record) {
        return SourceRecordUtils.getTableId(record);
    }
}
