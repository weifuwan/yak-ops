package io.yak.ops.metadata.catalog.postgresql;

import io.yak.ops.metadata.NamespaceLevel;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalog;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalogCapability;

public final class PostgreSQLCatalog extends JdbcCatalog {

    public PostgreSQLCatalog() {
        super("jdbc-postgresql", new JdbcCatalogCapability(NamespaceLevel.DATABASE, NamespaceLevel.SCHEMA));
    }
}
