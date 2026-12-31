package io.yak.ops.datasource2.connector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public interface PropertiesMetadata {

    List<PropertyEntry> entries();

    /** Validate only declared keys. Credentials can be supplied inline for probes or by reference. */
    default Map<String, String> validate(Map<String, String> properties, Map<String, String> references) {
        Map<String, String> result = new LinkedHashMap<>();
        int supplied = 0;
        for (PropertyEntry field : entries()) {
            String key = field.key();
            if (references.containsKey(key)) {
                String reference = references.get(key);
                if (!field.sensitive() || properties.containsKey(key) || reference == null
                        || reference.trim().isEmpty()) {
                    throw new IllegalArgumentException("Invalid credential reference for " + key);
                }
                supplied++;
                continue;
            }
            String value = properties.getOrDefault(key, field.defaultValue());
            if (properties.containsKey(key)) {
                supplied++;
                if (value == null) {
                    throw new IllegalArgumentException("Missing value for " + key);
                }
            }
            if (field.required() && (value == null || value.trim().isEmpty())) {
                throw new IllegalArgumentException("Missing required property " + key);
            }
            if (value != null) {
                result.put(key, value);
            }
        }
        if (supplied != properties.size() + references.size()) {
            throw new IllegalArgumentException("Unknown data source property");
        }
        return result;
    }
}
