package io.yak.ops.metadata.catalog.mysql;

import io.yak.ops.metadata.NamespaceLevel;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalog;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalogCapability;

public final class MySQLCatalog extends JdbcCatalog {

    public MySQLCatalog() {
        super("jdbc-mysql", new JdbcCatalogCapability(NamespaceLevel.DATABASE));
    }
}
