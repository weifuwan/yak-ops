package io.yak.ops.datasource2.provider.mysql;

import io.yak.ops.datasource2.provider.jdbc.MySQLCompatibleDataSource;
import io.yak.ops.meta.api.rel.TypeConverter;

import java.sql.Driver;
import java.sql.SQLException;

public class MySQLDataSource extends MySQLCompatibleDataSource {

    @Override
    public String shortName() {
        return "jdbc-mysql";
    }

    @Override
    protected Driver newDriver() throws SQLException {
        return new com.mysql.cj.jdbc.Driver();
    }

    @Override
    protected TypeConverter newTypeConverter() {
        return new MySQLTypeConverter();
    }
}
