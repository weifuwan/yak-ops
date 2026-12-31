package io.yak.ops.metadata.catalog.doris.operation;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.catalog.jdbc.operation.JdbcTablePartitionOperations;

public abstract class DorisTablePartitionOperations extends JdbcTablePartitionOperations {

    protected DorisTablePartitionOperations(Namespace root, DataSourceAccess access) {
        super(root, access);
    }
}
