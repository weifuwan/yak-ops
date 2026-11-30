package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.TableId;

import java.math.BigDecimal;

/** A fetched event together with the numeric key needed to checkpoint its progress. */
final class JdbcRecord {

    private final Event event;
    private final BigDecimal lastReadValue;
    private final TableId tableId;

    JdbcRecord(Event event, BigDecimal lastReadValue) {
        this(event, lastReadValue, null);
    }

    JdbcRecord(Event event, BigDecimal lastReadValue, TableId tableId) {
        this.event = event;
        this.lastReadValue = lastReadValue;
        this.tableId = tableId;
    }

    Event getEvent() {
        return event;
    }

    BigDecimal getLastReadValue() {
        return lastReadValue;
    }

    TableId getTableId() {
        return tableId;
    }
}
