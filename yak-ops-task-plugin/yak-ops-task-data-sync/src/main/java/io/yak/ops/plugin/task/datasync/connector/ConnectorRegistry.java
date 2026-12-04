package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.spi.enums.DbType;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.stream.Collectors;

/** Resolves independent source and sink capabilities through the installed SPI providers. */
public final class ConnectorRegistry {

    private final Map<String, SourceProvider> sources = new HashMap<>();
    private final Map<String, SinkProvider> sinks = new HashMap<>();

    public ConnectorRegistry() {
        ServiceLoader.load(SourceProvider.class).forEach(provider -> {
            String key = key(provider.getDbType(), provider.getConnectorType());
            if (sources.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Duplicate DATA_SYNC source provider: " + key);
            }
        });
        ServiceLoader.load(SinkProvider.class).forEach(provider -> {
            String key = key(provider.getDbType(), provider.getConnectorType());
            if (sinks.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Duplicate DATA_SYNC sink provider: " + key);
            }
        });
    }

    /** Validates that both selected datasource connectors are available. */
    public void validateConnectors(
            JsonNode definition,
            DataSourceParameters sourceResource,
            DataSourceParameters sinkResource) {
        JsonNode source = definition.path("source");
        JsonNode sink = definition.path("sink");
        source(sourceResource.getType(), source.path("type").asText());
        sink(sinkResource.getType(), sink.path("type").asText());
    }

    public SourceProvider source(DbType type, String connector) {
        SourceProvider provider = sources.get(key(type, connector));
        if (provider != null) {
            return provider;
        }
        java.util.List<SourceProvider> matches =
                sources.values().stream()
                        .filter(candidate -> candidate.supports(type, connector))
                        .collect(java.util.stream.Collectors.toList());
        if (matches.size() == 1) {
            return matches.get(0);
        }
        if (matches.size() > 1) {
            throw new IllegalStateException(
                    "Ambiguous DATA_SYNC source providers for " + key(type, connector));
        }
        throw new IllegalArgumentException("No DATA_SYNC source provider for " + key(type, connector));
    }

    public SinkProvider sink(DbType type, String connector) {
        SinkProvider provider = sinks.get(key(type, connector));
        if (provider == null) {
            throw new IllegalArgumentException("No DATA_SYNC sink provider for " + key(type, connector));
        }
        return provider;
    }

    public List<String> supportedSourceTypes(String connector) {
        return Arrays.stream(DbType.values())
                .filter(type -> sources.values().stream().anyMatch(provider -> provider.supports(type, connector)))
                .map(Enum::name)
                .sorted()
                .collect(Collectors.toList());
    }

    public List<String> supportedSinkTypes() {
        return sinks.values().stream()
                .map(provider -> provider.getDbType().name())
                .distinct()
                .sorted()
                .collect(Collectors.toList());
    }

    public List<String> supportedSinkTypes(String connector) {
        return Arrays.stream(DbType.values())
                .filter(type -> sinks.values().stream().anyMatch(provider -> provider.getDbType() == type
                        && provider.getConnectorType().equalsIgnoreCase(connector)))
                .map(Enum::name)
                .sorted()
                .collect(Collectors.toList());
    }

    private static String key(DbType type, String connector) {
        return type.name() + ":" + connector;
    }
}
