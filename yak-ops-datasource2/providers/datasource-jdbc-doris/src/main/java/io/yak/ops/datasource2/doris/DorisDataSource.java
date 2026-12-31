package io.yak.ops.datasource2.doris;

import io.yak.ops.datasource2.jdbc.JdbcDataSource;

public final class DorisDataSource extends JdbcDataSource {

    public DorisDataSource() {
        this(new DorisDataSourceCapability());
    }

    private DorisDataSource(DorisDataSourceCapability capability) {
        super("jdbc-doris", new DorisDataSourcePropertiesMetadata(capability), capability);
    }
}
