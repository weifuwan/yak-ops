package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.api.common.eventtime.Watermark;
import org.apache.flink.api.connector.source.SourceOutput;
import org.apache.flink.cdc.common.data.GenericRecordData;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JdbcRecordEmitterTest {

    @Test
    void doesNotAdvanceSplitProgressWhenOutputFails() {
        TableId tableId = TableId.tableId("inventory", "orders");
        JdbcSourceSplit split =
                new JdbcSourceSplit(
                        "orders-0",
                        tableId,
                        null,
                        "id",
                        BigDecimal.ZERO,
                        BigDecimal.TEN,
                        true,
                        BigDecimal.ONE);
        JdbcSourceSplitState splitState = new JdbcSourceSplitState(split);
        JdbcRecord record =
                new JdbcRecord(
                        DataChangeEvent.insertEvent(tableId, new GenericRecordData(0)),
                        BigDecimal.valueOf(2),
                        tableId);
        JdbcRecordEmitter emitter = new JdbcRecordEmitter(null);
        SourceOutput<Event> output =
                new SourceOutput<Event>() {
                    @Override
                    public void collect(Event event) {
                        assertEquals(
                                BigDecimal.ONE,
                                splitState.toSourceSplit().getLastReadValue());
                        throw new IllegalStateException("output failed");
                    }

                    @Override
                    public void collect(Event event, long timestamp) {
                        collect(event);
                    }

                    @Override
                    public void emitWatermark(Watermark watermark) {}

                    @Override
                    public void markIdle() {}

                    @Override
                    public void markActive() {}
                };

        assertThrows(
                IllegalStateException.class,
                () -> emitter.emitRecord(record, output, splitState));
        assertEquals(BigDecimal.ONE, splitState.toSourceSplit().getLastReadValue());
    }
}
