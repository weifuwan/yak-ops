package io.yak.ops.plugin.task.datasync.connector;

import org.apache.flink.cdc.common.configuration.ConfigOption;
import org.apache.flink.cdc.common.configuration.Configuration;
import org.apache.flink.cdc.common.factories.DataSinkFactory;
import org.apache.flink.cdc.common.factories.DataSourceFactory;
import org.apache.flink.cdc.common.factories.Factory;
import org.apache.flink.cdc.composer.utils.FactoryDiscoveryUtils;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;

/** Presentation metadata attached to an explicitly exposed factory option. */
@Getter
public final class ConnectorOption {
    private final ConfigOption<?> option;
    private final String label;
    private final String description;
    private final String suffix;
    private final String placeholder;
    private final String group;
    private final String groupLabel;
    private final boolean required;

    private ConnectorOption(Builder builder) {
        option = builder.option;
        label = builder.label;
        description = builder.description;
        suffix = builder.suffix;
        placeholder = builder.placeholder;
        group = builder.group;
        groupLabel = builder.groupLabel;
        required = builder.required;
    }

    public String getKey() { return option.key(); }

    public boolean isAdvanced() { return true; }

    public ConnectorOptionType getType() {
        Class<?> type = option.getClazz();
        if (!option.isList()) {
            if (type == Integer.class || type == Long.class) return ConnectorOptionType.INTEGER;
            if (type == Double.class || type == Float.class) return ConnectorOptionType.DECIMAL;
            if (type == Boolean.class) return ConnectorOptionType.BOOLEAN;
            if (type == String.class || type == Duration.class) return ConnectorOptionType.STRING;
        }
        throw new IllegalArgumentException("Unsupported connector option type for " + getKey());
    }

    public Object getDefaultValue() {
        Object value = option.defaultValue();
        if (value instanceof Duration) {
            Duration duration = (Duration) value;
            if (duration.getNano() == 0) return duration.getSeconds() + "s";
            return duration.toMillis() + "ms";
        }
        return value;
    }

    public Number getMin() {
        if (option.getClazz() == Duration.class) return null;
        return option.minimum();
    }

    public Number getMax() {
        if (option.getClazz() == Duration.class) return null;
        return option.maximum();
    }

    public void validate(String endpoint, JsonNode value) {
        if (!value.isValueNode() || value.isNull()
                || (getType() == ConnectorOptionType.STRING && !value.isTextual())) {
            throw new IllegalArgumentException(endpoint + "." + getKey() + " has an invalid type");
        }
        try {
            validateNative(option, value.asText());
        } catch (IllegalArgumentException | ArithmeticException ex) {
            String message = endpoint + "." + getKey() + " 参数值无效";
            if (getMin() != null) message += "，最小值 " + getMin();
            if (getMax() != null) message += "，最大值 " + getMax();
            throw new IllegalArgumentException(message, ex);
        }
    }

    private static <T> void validateNative(ConfigOption<T> option, String value) {
        Configuration config = Configuration.fromMap(Map.of(option.key(), value));
        option.validateValue(config.get(option));
    }

    public static Catalog source(String connector) {
        return new Catalog(FactoryDiscoveryUtils.getFactoryByIdentifier(connector, DataSourceFactory.class));
    }

    public static Catalog sink(String connector) {
        return new Catalog(FactoryDiscoveryUtils.getFactoryByIdentifier(connector, DataSinkFactory.class));
    }

    public static final class Catalog {
        private final Map<String, ConfigOption<?>> available = new HashMap<>();
        private final Set<ConfigOption<?>> required;

        private Catalog(Factory factory) {
            required = factory.requiredOptions();
            required.forEach(option -> available.put(option.key(), option));
            factory.optionalOptions().forEach(option -> available.put(option.key(), option));
        }

        public Builder expose(String key, String label) {
            ConfigOption<?> option = available.remove(key);
            if (option == null) {
                throw new IllegalArgumentException("Unknown or duplicate connector option: " + key);
            }
            return new Builder(option, label, required.contains(option));
        }
    }

    /** Platform policy for prefixed properties outside the factory's named options. */
    public static Builder custom(ConfigOption<?> option, String label) {
        return new Builder(option, label, false);
    }

    public static final class Builder {
        private final ConfigOption<?> option;
        private final String label;
        private final boolean required;
        private String description = "";
        private String suffix;
        private String placeholder;
        private String group = "general";
        private String groupLabel = "通用";

        private Builder(ConfigOption<?> option, String label, boolean required) {
            this.option = option;
            this.label = label;
            this.required = required;
        }

        public Builder description(String value) { description = value; return this; }
        public Builder suffix(String value) { suffix = value; return this; }
        public Builder placeholder(String value) { placeholder = value; return this; }
        public Builder group(String key, String label) { group = key; groupLabel = label; return this; }
        public ConnectorOption build() { return new ConnectorOption(this); }
    }
}
