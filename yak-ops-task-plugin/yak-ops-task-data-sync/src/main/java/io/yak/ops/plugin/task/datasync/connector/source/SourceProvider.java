package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.enums.DbType;

import java.util.Map;

public interface SourceProvider {

    DbType getDbType();

    String getConnectorType();

    default boolean supports(DbType type, String connectorType) {
        return getDbType() == type && getConnectorType().equalsIgnoreCase(connectorType);
    }

    Map<String, String> connectionOptions(DataSourceParameters source, long taskInstanceId, int parallelism);

    /**
     * Supplies a stable logical task identity to connectors that own persistent external resources.
     * Existing providers keep their current execution-specific behavior by using the default method.
     */
    default Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism, long logicalTaskId) {
        return connectionOptions(source, taskInstanceId, parallelism);
    }

    /** Supplies the source database identity to connectors with database-scoped external resources. */
    default Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism,
            long logicalTaskId, String sourceDatabase) {
        return connectionOptions(source, taskInstanceId, parallelism, logicalTaskId);
    }

    /** Releases connector-owned resources when a task definition is permanently archived. */
    default void releaseResources(DataSourceParameters source, long logicalTaskId) {
        // Most source connectors do not allocate persistent external resources.
    }

    default void releaseResources(
            DataSourceParameters source, long logicalTaskId, String sourceDatabase) {
        releaseResources(source, logicalTaskId);
    }
}
