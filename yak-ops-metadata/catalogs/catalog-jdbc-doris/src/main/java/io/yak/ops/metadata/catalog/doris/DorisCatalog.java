package io.yak.ops.metadata.catalog.doris;

import io.yak.ops.metadata.catalog.jdbc.JdbcCatalog;

public final class DorisCatalog extends JdbcCatalog {

    public DorisCatalog() {
        super("jdbc-doris", new DorisCatalogCapability());
    }
}
