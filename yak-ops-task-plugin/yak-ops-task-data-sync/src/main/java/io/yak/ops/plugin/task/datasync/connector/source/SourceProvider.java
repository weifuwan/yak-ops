package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.TableNamespace;
import io.yak.ops.plugin.task.datasync.pipeline.common.SourceType;
import io.yak.ops.spi.enums.DbType;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public interface SourceProvider {
    default String namespace(DataSourceParameters resource) {
        return TableNamespace.resolve(resource);
    }

    DbType getDbType();
    String getConnectorType();

    String getLabel();

    SourceType getSourceType();

    default boolean supportsTableExclusions() { return getSourceType().isRealtime(); }

    default boolean supportsSchemaEvolution() { return getSourceType().isRealtime(); }

    default boolean hasPersistentResources() { return false; }

    default void validateTaskIdentity(long logicalTaskId) { }

    default Map<String, Object> getInitialOptions() { return Collections.emptyMap(); }

    default boolean supports(DbType type, String connectorType) {
        return getDbType() == type && getConnectorType().equalsIgnoreCase(connectorType);
    }

    Map<String, String> connectionOptions(DataSourceParameters source, long taskInstanceId, int parallelism);

    /** User-configurable options exposed by this source connector. */
    default List<ConnectorOption> getOptions() { return Collections.emptyList(); }

    /** Prefixes accepted for connector-specific options not listed in the standard schema. */
    default List<String> getCustomOptionPrefixes() { return Collections.emptyList(); }

    default Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism, long logicalTaskId) {
        return connectionOptions(source, taskInstanceId, parallelism);
    }

    default Map<String, String> connectionOptions(
            DataSourceParameters source, long taskInstanceId, int parallelism,
            long logicalTaskId, String sourceDatabase) {
        return connectionOptions(source, taskInstanceId, parallelism, logicalTaskId);
    }

    default void releaseResources(DataSourceParameters source, long logicalTaskId) {
        // Most source connectors do not allocate persistent external resources.
    }

    default void releaseResources(DataSourceParameters source, long logicalTaskId, String sourceDatabase) {
        releaseResources(source, logicalTaskId);
    }
}
