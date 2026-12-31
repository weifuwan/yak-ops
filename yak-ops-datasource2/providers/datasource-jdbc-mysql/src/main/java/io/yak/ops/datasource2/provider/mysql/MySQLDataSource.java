package io.yak.ops.datasource2.provider.mysql;


import io.yak.ops.datasource2.provider.jdbc.JdbcDataSource;

/**
 * MySQL 数据源实现。
 */
public class MySQLDataSource extends JdbcDataSource {

    @Override
    public String shortName() {
        return "jdbc-mysql";
    }
}