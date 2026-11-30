package org.apache.flink.cdc.connectors.jdbc.enumerator;

import org.apache.flink.api.connector.source.SourceEvent;

/** Reader-to-enumerator notification that a bounded JDBC split was fully consumed. */
public final class JdbcSplitFinishedEvent implements SourceEvent {

    private static final long serialVersionUID = 1L;

    private final String splitId;

    public JdbcSplitFinishedEvent(String splitId) {
        this.splitId = splitId;
    }

    public String getSplitId() {
        return splitId;
    }
}
