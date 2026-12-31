package io.yak.ops.datasource2.doris;

import io.yak.ops.datasource2.jdbc.JdbcDataSourcePropertiesMetadata;

public final class DorisDataSourcePropertiesMetadata extends JdbcDataSourcePropertiesMetadata {

    public DorisDataSourcePropertiesMetadata(DorisDataSourceCapability capability) {
        super(capability);
    }
}
