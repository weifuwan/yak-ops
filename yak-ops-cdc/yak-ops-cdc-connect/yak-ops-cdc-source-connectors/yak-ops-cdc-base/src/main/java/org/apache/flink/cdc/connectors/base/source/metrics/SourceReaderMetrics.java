package org.apache.flink.cdc.connectors.base.source.metrics;

import io.debezium.data.Envelope;
import io.debezium.relational.TableId;
import org.apache.kafka.connect.source.SourceRecord;

/** Contract for execution-level and table-level CDC source-reader metrics. */
public interface SourceReaderMetrics {

    long UNDEFINED = -1L;

    long getFetchDelay();
    void recordFetchDelay(long fetchDelay);
    void addNumRecordsInErrors(long delta);
    void updateLastReceivedEventTime(Long eventTimestamp);
    void markRecord();
    void updateRecordCounters(SourceRecord record);
    void updateSourceOffset(SourceOffset offset);
    void recordDataChange(TableId tableId, Envelope.Operation operation);
    void recordSchemaChange(TableId tableId);
}
