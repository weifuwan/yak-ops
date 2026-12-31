package io.yak.ops.metadata.catalog.jdbc;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.connector.BaseTable;

public abstract class JdbcTable extends BaseTable {

    protected JdbcTable(NameIdentifier identifier) {
        super(identifier);
    }

    public abstract String jdbcTableName();
}
