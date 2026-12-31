package io.yak.ops.metadata.catalog;

import io.yak.ops.datasource2.DataSource;
import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Catalog;
import io.yak.ops.metadata.CatalogProvider;
import io.yak.ops.metadata.exceptions.NoSuchCatalogException;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;

/** Resolves an existing source to an installed metadata provider without copying its credentials. */
public final class CatalogManager {

    private final Map<String, CatalogProvider> providers;

    public CatalogManager(ClassLoader loader) {
        Map<String, CatalogProvider> discovered = new LinkedHashMap<>();
        for (CatalogProvider provider : ServiceLoader.load(CatalogProvider.class, loader)) {
            String key = provider.shortName();
            if (key == null || key.trim().isEmpty() || discovered.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Invalid or duplicate catalog provider: " + key);
            }
        }
        this.providers = Collections.unmodifiableMap(discovered);
    }

    public Set<String> providerNames() {
        return providers.keySet();
    }

    public Catalog resolve(DataSourceAccess access, long projectCode, long dataSourceId) {
        DataSource source = access.loadDataSource(projectCode, dataSourceId);
        if (source.projectCode() != projectCode || source.id() != dataSourceId || !source.enabled()) {
            throw new NoSuchCatalogException("Unavailable data source: " + dataSourceId);
        }
        CatalogProvider provider = providers.get(source.provider());
        if (provider == null) {
            throw new NoSuchCatalogException("No catalog for provider: " + source.provider());
        }
        return provider.catalog();
    }
}
