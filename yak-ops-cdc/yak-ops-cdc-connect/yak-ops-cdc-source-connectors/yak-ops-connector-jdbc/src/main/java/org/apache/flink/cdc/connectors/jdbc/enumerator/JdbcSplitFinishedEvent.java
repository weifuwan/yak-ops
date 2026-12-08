package org.apache.flink.cdc.connectors.jdbc.enumerator;

import org.apache.flink.api.connector.source.SourceEvent;
import org.apache.flink.cdc.common.event.TableId;

/** Reader-to-enumerator notification that a bounded JDBC split was fully consumed. */
public final class JdbcSplitFinishedEvent implements SourceEvent {

    private static final long serialVersionUID = 1L;

    private final String splitId;
    private final TableId tableId;

    public JdbcSplitFinishedEvent(String splitId) {
        this(splitId, null);
    }

    public JdbcSplitFinishedEvent(String splitId, TableId tableId) {
        this.splitId = splitId;
        this.tableId = tableId;
    }

    public String getSplitId() {
        return splitId;
    }

    public TableId getTableId() {
        return tableId;
    }
}
