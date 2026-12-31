package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.DataSource;
import io.yak.ops.datasource2.connector.PropertiesMetadata;
import io.yak.ops.datasource2.connector.PropertyEntry;
import io.yak.ops.datasource2.credential.CredentialStore;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Only newly staged credentials are rolled back on a failed validation or version conflict. */
final class RegistrationCredentials implements AutoCloseable {

    private final CredentialStore store;
    private final DataSource source;
    private final Map<String, String> staged = new LinkedHashMap<>();

    RegistrationCredentials(CredentialStore store, DataSource source) {
        this.store = store;
        this.source = source;
    }

    void stage(PropertiesMetadata metadata, Map<String, String> properties, Map<String, String> references) {
        metadata.validate(properties, references);
        for (PropertyEntry entry : metadata.entries()) {
            String key = entry.key();
            if (entry.sensitive() && properties.containsKey(key)) {
                char[] value = properties.remove(key).toCharArray();
                try {
                    String reference = Objects.requireNonNull(
                            store.store(source.projectCode(), source.id(), key, value), "credential reference");
                    staged.put(key, reference);
                    references.put(key, reference);
                } finally {
                    Arrays.fill(value, '\0');
                }
            }
        }
    }

    void commit() {
        staged.clear();
    }

    @Override
    public void close() {
        for (String reference : staged.values()) {
            store.delete(source.projectCode(), source.id(), reference);
        }
    }
}
