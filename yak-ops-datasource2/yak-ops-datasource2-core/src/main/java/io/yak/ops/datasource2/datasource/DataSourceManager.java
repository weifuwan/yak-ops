package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.DataSourceProvider;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;

/** Provider discovery shared by hosts that supply persistence and session management. */
public abstract class DataSourceManager implements DataSourceDispatcher {

    private final Map<String, DataSourceProvider> providers;

    public DataSourceManager(ClassLoader loader) {
        Map<String, DataSourceProvider> discovered = new LinkedHashMap<>();
        for (DataSourceProvider provider : ServiceLoader.load(DataSourceProvider.class, loader)) {
            String key = provider.shortName();
            if (key == null || key.trim().isEmpty() || discovered.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Invalid or duplicate data source provider: " + key);
            }
        }
        this.providers = Collections.unmodifiableMap(discovered);
    }

    public Set<String> providerNames() {
        return providers.keySet();
    }

    @Override
    public DataSourceProvider provider(String shortName) {
        DataSourceProvider provider = providers.get(shortName);
        if (provider == null) {
            throw new IllegalArgumentException("Unknown data source provider: " + shortName);
        }
        return provider;
    }
}
