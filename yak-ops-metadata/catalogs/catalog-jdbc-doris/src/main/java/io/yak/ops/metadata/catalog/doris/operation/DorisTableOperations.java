package io.yak.ops.metadata.catalog.doris.operation;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.catalog.jdbc.operation.JdbcTableOperations;

public abstract class DorisTableOperations extends JdbcTableOperations {

    protected DorisTableOperations(Namespace root, DataSourceAccess access) {
        super(root, access);
    }
}
