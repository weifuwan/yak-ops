package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.spi.enums.DbType;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

/** Resolves connector capabilities and parameter schemas through installed SPI providers. */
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

    public void validateConnectors(
            JsonNode definition, DataSourceParameters sourceResource, DataSourceParameters sinkResource) {
        JsonNode source = definition.path("source");
        JsonNode sink = definition.path("sink");
        source(sourceResource.getType(), source.path("type").asText());
        sink(sinkResource.getType(), sink.path("type").asText());
    }

    /** Validates declared option types/ranges and connector-owned custom property namespaces. */
    public void validateConnectorOptions(
            JsonNode definition, DataSourceParameters sourceResource, DataSourceParameters sinkResource) {
        JsonNode source = definition.path("source");
        JsonNode sink = definition.path("sink");
        SourceProvider sourceProvider = source(sourceResource.getType(), source.path("type").asText());
        SinkProvider sinkProvider = sink(sinkResource.getType(), sink.path("type").asText());
        validateEndpointOptions(source, sourceProvider.getOptions(),
                sourceProvider.getCustomOptionPrefixes(), "source");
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

    public List<String> supportedSourceTypes(String connector) {
        return Arrays.stream(DbType.values())
                .filter(type -> sources.values().stream().anyMatch(provider -> provider.supports(type, connector)))
                .map(Enum::name).sorted().collect(Collectors.toList());
    }

    public List<String> supportedSinkTypes() {
        return Arrays.stream(DbType.values())
                .filter(type -> sinks.values().stream().anyMatch(provider ->
                        provider.supports(type, provider.getConnectorType())))
                .map(Enum::name).distinct().sorted().collect(Collectors.toList());
    }

    public List<String> supportedSinkTypes(String connector) {
        return Arrays.stream(DbType.values())
                .filter(type -> sinks.values().stream().anyMatch(provider -> provider.supports(type, connector)))
                .map(Enum::name).sorted().collect(Collectors.toList());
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
            validateOptionValue(endpointName, option, value);
        }

        Set<String> knownPrefixes = new HashSet<>();
        sources.values().forEach(provider -> knownPrefixes.addAll(provider.getCustomOptionPrefixes()));
        sinks.values().forEach(provider -> knownPrefixes.addAll(provider.getCustomOptionPrefixes()));
        endpoint.fields().forEachRemaining(field -> {
            String fieldName = field.getKey();
            for (String prefix : knownPrefixes) {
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

    private static void validateOptionValue(String endpointName, ConnectorOption option, JsonNode value) {
        String field = endpointName + "." + option.getKey();
        BigDecimal number = null;
        switch (option.getType()) {
            case INTEGER:
                number = decimalValue(value, field);
                if (number.stripTrailingZeros().scale() > 0) {
                    throw new IllegalArgumentException(field + " must be an integer");
                }
                break;
            case DECIMAL:
                number = decimalValue(value, field);
                break;
            case BOOLEAN:
                if (!(value.isBoolean() || (value.isTextual()
                        && ("true".equalsIgnoreCase(value.asText())
                                || "false".equalsIgnoreCase(value.asText()))))) {
                    throw new IllegalArgumentException(field + " must be a boolean");
                }
                break;
            case STRING:
                if (!value.isTextual()) throw new IllegalArgumentException(field + " must be a string");
                break;
            default:
                throw new IllegalArgumentException(field + " has an unsupported option type");
        }
        if (number != null) {
            if (option.getMin() != null
                    && number.compareTo(new BigDecimal(option.getMin().toString())) < 0) {
                throw new IllegalArgumentException(field + " must be greater than or equal to " + option.getMin());
            }
            if (option.getMax() != null
                    && number.compareTo(new BigDecimal(option.getMax().toString())) > 0) {
                throw new IllegalArgumentException(field + " must be less than or equal to " + option.getMax());
            }
        }
    }

    private static BigDecimal decimalValue(JsonNode value, String field) {
        if (!(value.isNumber() || value.isTextual())) {
            throw new IllegalArgumentException(field + " must be numeric");
        }
        try {
            return new BigDecimal(value.asText().trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(field + " must be numeric", exception);
        }
    }

    private static String key(DbType type, String connector) {
        return type.name() + ":" + connector.toLowerCase(java.util.Locale.ROOT);
    }
}
