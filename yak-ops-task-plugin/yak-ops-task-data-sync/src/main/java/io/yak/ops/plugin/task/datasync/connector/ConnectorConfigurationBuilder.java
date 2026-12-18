package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/** Builds runtime connection options from the installed source and sink providers. */
public final class ConnectorConfigurationBuilder {

    private final ConnectorRegistry registry;

    public ConnectorConfigurationBuilder() {
        this(ConnectorRegistry.installed());
    }

    public ConnectorConfigurationBuilder(ConnectorRegistry registry) {
        this.registry = registry;
    }

    public void validate(
            JsonNode definition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        registry.validateConnectorOptions(definition, sourceResource, sinkResource);
    }

    public void validateTaskIdentity(DataSourceParameters resource, JsonNode endpoint, long logicalTaskId) {
        registry.source(resource.getType(), endpoint.path("type").asText()).validateTaskIdentity(logicalTaskId);
    }

    public boolean supportsSchemaPath(DataSourceParameters resource, JsonNode endpoint) {
        return registry.sink(resource.getType(), endpoint.path("type").asText()).supportsSchemaPath(resource.getType());
    }

    public Map<String, String> sourceOptions(
            DataSourceParameters resource,
            JsonNode endpoint,
            long taskInstanceId,
            int parallelism,
            long logicalTaskId,
            String sourceDatabase) {
        SourceProvider provider = registry.source(resource.getType(), endpoint.path("type").asText());
        return provider.connectionOptions(
                resource, taskInstanceId, parallelism, logicalTaskId, sourceDatabase);
    }

    public Map<String, String> sinkOptions(
            DataSourceParameters resource,
            JsonNode endpoint,
            ExecutionMode executionMode) {
        SinkProvider provider = registry.sink(resource.getType(), endpoint.path("type").asText());
        Map<String, String> options = new LinkedHashMap<>(provider.connectionOptions(resource));

        for (ConnectorOption option : provider.getOptions()) {
            JsonNode configured = endpoint.get(option.getKey());
            if (configured != null && !configured.isNull()) {
                options.remove(option.getKey());
                continue;
            }
            Object defaultValue = option.getDefaultValue();
            if (defaultValue != null && !options.containsKey(option.getKey())) {
                options.put(option.getKey(), String.valueOf(defaultValue));
            }
        }

        options.putAll(provider.executionOptions(executionMode));
        return options;
    }
}
