package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.spi.enums.DbType;

import java.util.Collections;
import java.util.List;

public interface ConnectorProvider {

    enum Direction {
        SOURCE,
        SINK
    }

    DbType getDbType();

    String getConnectorType();

    default boolean supports(DbType type, String connectorType) {
        return getDbType() == type && getConnectorType().equalsIgnoreCase(connectorType);
    }

    default List<ConnectorOption> getOptions() {
        return Collections.emptyList();
    }

    default List<String> getCustomOptionPrefixes() {
        return Collections.emptyList();
    }
}
