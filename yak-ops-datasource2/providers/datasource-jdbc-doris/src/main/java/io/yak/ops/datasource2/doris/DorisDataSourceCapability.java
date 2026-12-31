package io.yak.ops.datasource2.doris;

import io.yak.ops.datasource2.jdbc.JdbcDataSourceCapability;

public final class DorisDataSourceCapability extends JdbcDataSourceCapability {

    @Override
    public boolean requiresDatabase() {
        return false;
    }
}
