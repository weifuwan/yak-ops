package io.yak.ops.datasource2.mysql;

import io.yak.ops.datasource2.jdbc.JdbcDataSource;
import io.yak.ops.datasource2.jdbc.JdbcDataSourceCapability;
import io.yak.ops.datasource2.jdbc.JdbcDataSourceOperations;
import io.yak.ops.datasource2.jdbc.JdbcDataSourcePropertiesMetadata;

public final class MySQLDataSource extends JdbcDataSource {

    public MySQLDataSource() {
        this(new JdbcDataSourceCapability() {

            @Override
            public boolean requiresDatabase() {
                return false;
            }
        });
    }

    private MySQLDataSource(JdbcDataSourceCapability capability) {
        super("jdbc-mysql", new JdbcDataSourcePropertiesMetadata(capability), capability);
    }

    @Override
    public JdbcDataSourceOperations newOps() {
        return new MySQLDataSourceOperations(this);
    }
}
