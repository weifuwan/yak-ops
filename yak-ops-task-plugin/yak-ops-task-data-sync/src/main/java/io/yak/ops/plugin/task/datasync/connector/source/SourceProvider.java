package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorProvider;
import io.yak.ops.plugin.task.datasync.connector.TableNamespace;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.spi.enums.DbType;

import java.util.Collections;
import java.util.Map;

public interface SourceProvider extends ConnectorProvider {
    default TableNamespace namespace(DataSourceParameters resource) {
        return TableNamespace.resolve(resource, requiresSchema(resource.getType()));
    }

    String getLabel();

    default Mode mode() { return Mode.REALTIME; }

    default boolean supportsChunkKey() { return false; }

    enum SchemaRequirement {
        NONE,
        OPTIONAL,
        REQUIRED
    }

    default SchemaRequirement schemaPolicy() {
        return SchemaRequirement.NONE;
    }

    default boolean requiresSchema(DbType type) { return schemaPolicy() == SchemaRequirement.REQUIRED; }

    default boolean supportsTableExclusions() { return mode() == Mode.REALTIME; }

    default boolean supportsSchemaEvolution() { return mode() == Mode.REALTIME; }

    default boolean hasPersistentResources() { return false; }

    default void validateTaskIdentity(long logicalTaskId) { }

    default Map<String, Object> getInitialOptions() { return Collections.emptyMap(); }

    Map<String, String> connectionOptions(DataSourceParameters source, long taskInstanceId, int parallelism);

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
