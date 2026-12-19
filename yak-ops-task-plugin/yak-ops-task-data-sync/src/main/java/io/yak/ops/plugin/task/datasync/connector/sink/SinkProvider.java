package io.yak.ops.plugin.task.datasync.connector.sink;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorProvider;
import io.yak.ops.plugin.task.datasync.connector.TableNamespace;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.spi.enums.DbType;

import java.util.Collections;
import java.util.Map;

public interface SinkProvider extends ConnectorProvider {
    default TableNamespace namespace(DataSourceParameters resource) {
        return TableNamespace.resolve(resource, supportsSchemaPath(resource.getType()));
    }

    default boolean supportsSchemaPath() {
        return false;
    }

    default boolean supportsSchemaPath(DbType type) {
        return supportsSchemaPath();
    }

    Map<String, String> connectionOptions(DataSourceParameters sink);

    /** Options derived from the selected execution mode. */
    default Map<String, String> executionOptions(ExecutionMode executionMode) {
        return Collections.emptyMap();
    }
}
