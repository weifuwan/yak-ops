package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.api.connector.source.SourceOutput;
import org.apache.flink.cdc.common.event.CreateTableEvent;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.connector.base.source.reader.RecordEmitter;

import java.util.HashSet;
import java.util.Set;

/** Updates split progress and emits JDBC events into the Flink CDC pipeline. */
public final class JdbcRecordEmitter
        implements RecordEmitter<JdbcRecord, Event, JdbcSourceSplitState> {

    private final Set<TableId> emittedSchemas = new HashSet<>();
    private final JdbcSourceReaderMetrics metrics;

    public JdbcRecordEmitter(JdbcSourceReaderMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    public void emitRecord(
            JdbcRecord record, SourceOutput<Event> output, JdbcSourceSplitState splitState) {
        Event event = record.getEvent();
        if (event instanceof CreateTableEvent) {
            TableId tableId = ((CreateTableEvent) event).tableId();
            if (!emittedSchemas.contains(tableId)) {
                output.collect(event);
                emittedSchemas.add(tableId);
            }
            metrics.registerTable(record.getTableId());
            return;
        }
        output.collect(event);
        if (record.getLastReadValue() != null) {
            splitState.setLastReadValue(record.getLastReadValue());
        }
        if (event instanceof DataChangeEvent) {
            metrics.recordRead(record.getTableId());
        }
    }
}
