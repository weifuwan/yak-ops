package io.yak.ops.plugin.task.datasync.connector.sink;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.TableNamespace;
import io.yak.ops.spi.enums.DbType;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public interface SinkProvider {
    default TableNamespace namespace(DataSourceParameters resource) {
        return TableNamespace.resolve(resource, supportsSchemaPath(resource.getType()));
    }

    DbType getDbType();
    String getConnectorType();

    default boolean supportsSchemaPath() {
        return false;
    }

    default boolean supportsSchemaPath(DbType type) {
        return supportsSchemaPath();
    }

    default boolean supports(DbType type, String connectorType) {
        return getDbType() == type && getConnectorType().equalsIgnoreCase(connectorType);
    }

    Map<String, String> connectionOptions(DataSourceParameters sink);

    /** Options derived from the selected execution mode. */
    default Map<String, String> executionOptions(ExecutionMode executionMode) {
        return Collections.emptyMap();
    }

    /** User-configurable options exposed by this sink connector. */
    default List<ConnectorOption> getOptions() { return Collections.emptyList(); }

    /** Prefixes accepted for connector-specific options not listed in the standard schema. */
    default List<String> getCustomOptionPrefixes() { return Collections.emptyList(); }
}
