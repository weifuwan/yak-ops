package io.yak.ops.datasource2.postgresql;

import io.yak.ops.datasource2.jdbc.JdbcDataSource;
import io.yak.ops.datasource2.jdbc.JdbcDataSourceCapability;
import io.yak.ops.datasource2.jdbc.JdbcDataSourcePropertiesMetadata;

public final class PostgreSQLDataSource extends JdbcDataSource {

    public PostgreSQLDataSource() {
        this(new JdbcDataSourceCapability());
    }

    private PostgreSQLDataSource(JdbcDataSourceCapability capability) {
        super("jdbc-postgresql", new JdbcDataSourcePropertiesMetadata(capability), capability);
    }
}
