package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorProvider.Direction;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.spi.enums.DbType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

/** Resolves connector capabilities and parameter schemas through installed SPI providers. */
public final class ConnectorRegistry {
    private final Map<String, SourceProvider> sources = new HashMap<>();
    private final Map<String, SinkProvider> sinks = new HashMap<>();
    private final Map<String, SourceProvider> sourceProfiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String, SinkProvider> sinkProfiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Set<String> knownCustomPrefixes;

    public ConnectorRegistry() {
        ServiceLoader.load(SourceProvider.class).forEach(provider -> {
            SourceProvider profile = sourceProfiles.putIfAbsent(provider.getConnectorType(), provider);
            if (profile != null && (profile.mode() != provider.mode()
                    || profile.schemaPolicy() != provider.schemaPolicy()
                    || profile.supportsChunkKey() != provider.supportsChunkKey()
                    || profile.supportsTableExclusions() != provider.supportsTableExclusions()
                    || profile.supportsSchemaEvolution() != provider.supportsSchemaEvolution()
                    || profile.hasPersistentResources() != provider.hasPersistentResources()
                    || !profile.getInitialOptions().equals(provider.getInitialOptions()))) {
                throw new IllegalStateException("Conflicting source profiles: " + provider.getConnectorType());
            }
            String key = key(provider.getDbType(), provider.getConnectorType());
            if (sources.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Duplicate DATA_SYNC source provider: " + key);
            }
        });
        ServiceLoader.load(SinkProvider.class).forEach(provider -> {
            SinkProvider profile = sinkProfiles.putIfAbsent(provider.getConnectorType(), provider);
            if (profile != null && profile.supportsSchemaPath() != provider.supportsSchemaPath()) {
                throw new IllegalStateException("Conflicting sink profiles: " + provider.getConnectorType());
            }
            String key = key(provider.getDbType(), provider.getConnectorType());
            if (sinks.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Duplicate DATA_SYNC sink provider: " + key);
            }
        });
        Set<String> prefixes = new HashSet<>();
        sources.values().forEach(provider -> prefixes.addAll(provider.getCustomOptionPrefixes()));
        sinks.values().forEach(provider -> prefixes.addAll(provider.getCustomOptionPrefixes()));
        knownCustomPrefixes = Set.copyOf(prefixes);
    }

    /** Validates declared option types/ranges and connector-owned custom property namespaces. */
    public void validateConnectorOptions(
            JsonNode definition, DataSourceParameters sourceResource, DataSourceParameters sinkResource) {
        JsonNode source = definition.path("source");
        JsonNode sink = definition.path("sink");
        SourceProvider sourceProvider = source(sourceResource.getType(), source.path("type").asText());
        SinkProvider sinkProvider = sink(sinkResource.getType(), sink.path("type").asText());
        validateSourceOptions(source, sourceProvider);
        validateEndpointOptions(sink, sinkProvider.getOptions(),
                sinkProvider.getCustomOptionPrefixes(), "sink");
    }

    public SourceProvider source(DbType type, String connector) {
        SourceProvider provider = sources.get(key(type, connector));
        if (provider != null) return provider;
        List<SourceProvider> matches = sources.values().stream()
                .filter(candidate -> candidate.supports(type, connector)).collect(Collectors.toList());
        if (matches.size() == 1) return matches.get(0);
        if (matches.size() > 1) {
            throw new IllegalStateException("Ambiguous DATA_SYNC source providers for " + key(type, connector));
        }
        throw new IllegalArgumentException("No DATA_SYNC source provider for " + key(type, connector));
    }

    public SinkProvider sink(DbType type, String connector) {
        SinkProvider provider = sinks.get(key(type, connector));
        if (provider != null) return provider;
        List<SinkProvider> matches = sinks.values().stream()
                .filter(candidate -> candidate.supports(type, connector)).collect(Collectors.toList());
        if (matches.size() == 1) return matches.get(0);
        if (matches.size() > 1) {
            throw new IllegalStateException("Ambiguous DATA_SYNC sink providers for " + key(type, connector));
        }
        throw new IllegalArgumentException("No DATA_SYNC sink provider for " + key(type, connector));
    }

    private static final class Installed {
        private static final ConnectorRegistry INSTANCE = new ConnectorRegistry();
    }

    public static ConnectorRegistry installed() {
        return Installed.INSTANCE;
    }

    public List<SourceProvider> sourceProviders() {
        return new ArrayList<>(sourceProfiles.values());
    }

    public List<SinkProvider> sinkProviders() {
        return new ArrayList<>(sinkProfiles.values());
    }

    public SourceProvider sourceProfile(String connector) {
        SourceProvider profile = sourceProfiles.get(connector);
        if (profile == null) {
            throw new IllegalArgumentException("Unsupported DATA_SYNC source type: " + connector);
        }
        return profile;
    }

    public SinkProvider sinkProfile(String connector) {
        SinkProvider profile = sinkProfiles.get(connector);
        if (profile == null) {
            throw new IllegalArgumentException("Unsupported DATA_SYNC sink type: " + connector);
        }
        return profile;
    }

    public ConnectorProvider provider(Direction direction, DbType type, String connector) {
        switch (direction) {
            case SOURCE:
                return source(type, connector);
            case SINK:
                return sink(type, connector);
            default:
                throw new IllegalArgumentException("Unsupported direction " + direction);
        }
    }

    public List<String> schemaTypes(String connector, Direction direction) {
        return Arrays.stream(DbType.values()).filter(type -> {
            if (direction == Direction.SOURCE) {
                return sources.values().stream().anyMatch(p -> p.supports(type, connector) && p.requiresSchema(type));
            }
            return sinks.values().stream().anyMatch(p -> p.supports(type, connector) && p.supportsSchemaPath(type));
        }).map(Enum::name).sorted().collect(Collectors.toList());
    }

    public List<String> supportedSourceTypes(String connector) {
        return Arrays.stream(DbType.values())
                .filter(type -> sources.values().stream().anyMatch(provider -> provider.supports(type, connector)))
                .map(Enum::name).sorted().collect(Collectors.toList());
    }

    public List<String> supportedSinkTypes() {
        return Arrays.stream(DbType.values())
                .filter(type -> sinks.values().stream().anyMatch(provider ->
                        provider.supports(type, provider.getConnectorType())))
                .map(Enum::name).sorted().collect(Collectors.toList());
    }

    public List<String> supportedSinkTypes(String connector) {
        return Arrays.stream(DbType.values())
                .filter(type -> sinks.values().stream().anyMatch(provider -> provider.supports(type, connector)))
                .map(Enum::name).sorted().collect(Collectors.toList());
    }

    public void validateSourceOptions(JsonNode source, SourceProvider provider) {
        validateEndpointOptions(source, provider.getOptions(), provider.getCustomOptionPrefixes(), "source");
    }

    private void validateEndpointOptions(
            JsonNode endpoint, List<ConnectorOption> options,
            List<String> allowedCustomPrefixes, String endpointName) {
        for (ConnectorOption option : options) {
            JsonNode value = endpoint.get(option.getKey());
            if (value == null || value.isNull()) {
                if (option.isRequired()) {
                    throw new IllegalArgumentException(endpointName + "." + option.getKey() + " is required");
                }
                continue;
            }
            option.validate(endpointName, value);
        }

        endpoint.fields().forEachRemaining(field -> {
            String fieldName = field.getKey();
            for (String prefix : knownCustomPrefixes) {
                if (!fieldName.startsWith(prefix)) continue;
                boolean allowed = allowedCustomPrefixes.stream().anyMatch(fieldName::startsWith);
                if (!allowed) {
                    throw new IllegalArgumentException(
                            endpointName + "." + fieldName + " is not supported by this connector");
                }
                if (fieldName.length() == prefix.length()) {
                    throw new IllegalArgumentException(
                            endpointName + "." + fieldName + " requires a property name after " + prefix);
                }
                if (containsSensitiveCustomKey(fieldName)) {
                    throw new IllegalArgumentException(
                            endpointName + "." + fieldName
                                    + " contains credential material; configure credentials in the datasource");
                }
                if (!field.getValue().isValueNode()) {
                    throw new IllegalArgumentException(endpointName + "." + fieldName + " must be a scalar value");
                }
                break;
            }
        });
    }

    private static boolean containsSensitiveCustomKey(String key) {
        String normalized = key.replace("_", "").replace("-", "").toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("password")
                || normalized.contains("passwd")
                || normalized.contains("token")
                || normalized.contains("secret")
                || normalized.contains("accesskey")
                || normalized.contains("apikey")
                || normalized.contains("privatekey")
                || normalized.contains("credentials");
    }

    private static String key(DbType type, String connector) {
        return type.name() + ":" + connector.toLowerCase(java.util.Locale.ROOT);
    }
}
