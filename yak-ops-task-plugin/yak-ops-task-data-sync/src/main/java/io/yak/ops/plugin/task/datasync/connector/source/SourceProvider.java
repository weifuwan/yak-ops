package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.TableNamespace;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.spi.enums.DbType;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public interface SourceProvider {
    default TableNamespace namespace(DataSourceParameters resource) {
        return TableNamespace.resolve(resource, requiresSchema(resource.getType()));
    }

    DbType getDbType();
    String getConnectorType();

    String getLabel();

    default Mode mode() { return Mode.REALTIME; }

    default boolean supportsChunkKey() { return false; }

    default String schemaPolicy() { return "none"; }

    default boolean requiresSchema(DbType type) { return "required".equals(schemaPolicy()); }

    default boolean supportsTableExclusions() { return mode() == Mode.REALTIME; }

    default boolean supportsSchemaEvolution() { return mode() == Mode.REALTIME; }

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
