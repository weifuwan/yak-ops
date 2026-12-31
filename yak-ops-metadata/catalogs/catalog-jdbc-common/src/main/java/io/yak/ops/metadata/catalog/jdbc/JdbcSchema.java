package io.yak.ops.metadata.catalog.jdbc;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.connector.BaseSchema;

public abstract class JdbcSchema extends BaseSchema {

    protected JdbcSchema(NameIdentifier identifier) {
        super(identifier);
    }

    public abstract String jdbcSchemaName();
}
