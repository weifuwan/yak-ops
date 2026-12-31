package io.yak.ops.datasource2.mysql;

import io.yak.ops.datasource2.DataSourceProvider;

/**
 * MySQL data source provider.
 */
public class MySQLDataSource implements DataSourceProvider {

    @Override
    public String shortName() {
        return "jdbc-mysql";
    }
}