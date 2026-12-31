package io.yak.ops.datasource2.jdbc;

import io.yak.ops.datasource2.connector.BaseDataSource;
import io.yak.ops.datasource2.connector.capability.Capability;

public abstract class JdbcDataSource extends BaseDataSource {

    private final JdbcDataSourceCapability jdbc;

    protected JdbcDataSource(String provider, JdbcDataSourcePropertiesMetadata properties,
                             JdbcDataSourceCapability jdbc) {
        super(provider, properties, Capability.SQL);
        this.jdbc = jdbc;
    }

    public final JdbcDataSourceCapability jdbcCapability() {
        return jdbc;
    }
}
