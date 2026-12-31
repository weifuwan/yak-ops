package io.yak.ops.metadata.catalog.doris.operation;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.catalog.jdbc.operation.JdbcNamespaceOperations;

public abstract class DorisNamespaceOperations extends JdbcNamespaceOperations {

    protected DorisNamespaceOperations(Namespace root, DataSourceAccess access) {
        super(root, access);
    }
}
