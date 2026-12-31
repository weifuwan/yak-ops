package io.yak.ops.datasource2.jdbc;

import io.yak.ops.datasource2.connector.BasePropertiesMetadata;
import io.yak.ops.datasource2.connector.PropertyEntry;

public class JdbcDataSourcePropertiesMetadata extends BasePropertiesMetadata {

    public JdbcDataSourcePropertiesMetadata(JdbcDataSourceCapability jdbc) {
        super(new PropertyEntry("host", true, false),
                new PropertyEntry("port", true, false),
                new PropertyEntry("database", jdbc.requiresDatabase(), false),
                new PropertyEntry("username", true, false),
                new PropertyEntry("password", false, true));
    }
}
