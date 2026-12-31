package io.yak.ops.metadata.catalog.jdbc.operation;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalogOperations;

public abstract class JdbcNamespaceOperations extends JdbcCatalogOperations implements NamespaceOperation {

    protected JdbcNamespaceOperations(Namespace root, DataSourceAccess access) {
        super(root, access);
    }
}
