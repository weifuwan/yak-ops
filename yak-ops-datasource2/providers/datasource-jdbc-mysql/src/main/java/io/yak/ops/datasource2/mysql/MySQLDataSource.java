package io.yak.ops.datasource2.mysql;

import io.yak.ops.datasource2.core.connector.BaseDataSource;

/**
 * MySQL data source provider.
 */
public class MySQLDataSource extends BaseDataSource {

    @Override
    public String shortName() {
        return "jdbc-mysql";
    }
}