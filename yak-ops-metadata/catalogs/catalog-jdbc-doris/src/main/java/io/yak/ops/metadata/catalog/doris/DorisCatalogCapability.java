package io.yak.ops.metadata.catalog.doris;

import io.yak.ops.metadata.NamespaceLevel;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalogCapability;

public final class DorisCatalogCapability extends JdbcCatalogCapability {

    public DorisCatalogCapability() {
        super(NamespaceLevel.CATALOG, NamespaceLevel.DATABASE);
    }
}
