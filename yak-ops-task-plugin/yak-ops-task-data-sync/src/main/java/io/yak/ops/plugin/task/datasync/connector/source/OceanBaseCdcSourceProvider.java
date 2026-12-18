package io.yak.ops.plugin.task.datasync.connector.source;

import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.enums.DbType;

/** OceanBase CDC is available only for the MySQL-compatible Binlog Service. */
public final class OceanBaseCdcSourceProvider extends MySqlCdcSourceProvider {

    @Override
    public DbType getDbType() {
        return DbType.OCEANBASE;
    }

    @Override
    public String getLabel() {
        return "OceanBase CDC";
    }

    @Override
    public String getConnectorType() {
        return "oceanbase";
    }

    @Override
    protected String jdbcUrlPrefix() {
        return "jdbc:oceanbase://";
    }

    @Override
    protected int defaultPort() {
        return 2881;
    }

    @Override
    protected void validateConnectionParams(BaseConnectionParam params) {
        if (!"mysql".equalsIgnoreCase(params.getCompatibleMode())) {
            throw new IllegalArgumentException("OceanBase CDC requires MySQL compatibility mode and Binlog Service");
        }
    }
}
