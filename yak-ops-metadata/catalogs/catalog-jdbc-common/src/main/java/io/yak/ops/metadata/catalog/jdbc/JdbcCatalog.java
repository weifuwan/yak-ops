package io.yak.ops.metadata.catalog.jdbc;

import io.yak.ops.metadata.connector.BaseCatalog;

public abstract class JdbcCatalog extends BaseCatalog {

    protected JdbcCatalog(String provider, JdbcCatalogCapability capability) {
        super(provider, capability);
    }
}
