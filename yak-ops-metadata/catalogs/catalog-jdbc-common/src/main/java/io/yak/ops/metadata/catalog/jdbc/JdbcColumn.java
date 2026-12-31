package io.yak.ops.metadata.catalog.jdbc;

import io.yak.ops.metadata.connector.BaseColumn;
import io.yak.ops.metadata.rel.types.Type;

public abstract class JdbcColumn extends BaseColumn {

    protected JdbcColumn(String name, Type type) {
        super(name, type);
    }

    public abstract int jdbcType();
}
