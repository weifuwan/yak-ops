package io.yak.ops.metadata.catalog.jdbc.operation;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalogOperations;

public abstract class JdbcTableOperations extends JdbcCatalogOperations implements TableOperation {

    protected JdbcTableOperations(Namespace root, DataSourceAccess access) {
        super(root, access);
    }
}
