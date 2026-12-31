package io.yak.ops.datasource2.jdbc;

import io.yak.ops.datasource2.connector.DataSourceOperations;

public interface JdbcDataSourceOperations extends DataSourceOperations {

    JdbcSession openJdbcSession();
}
