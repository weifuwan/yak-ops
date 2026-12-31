package io.yak.ops.metadata.catalog.jdbc.operation;

import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.catalog.jdbc.JdbcCatalogOperations;
import io.yak.ops.metadata.rel.SupportsPartitions;

public abstract class JdbcTablePartitionOperations extends JdbcCatalogOperations implements SupportsPartitions {

    protected JdbcTablePartitionOperations(Namespace root, DataSourceAccess access) {
        super(root, access);
    }
}
