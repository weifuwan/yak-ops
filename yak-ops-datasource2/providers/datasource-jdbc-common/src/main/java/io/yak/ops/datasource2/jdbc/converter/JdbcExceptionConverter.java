package io.yak.ops.datasource2.jdbc.converter;

import io.yak.ops.datasource2.exceptions.DataSourceException;

import java.sql.SQLException;

@FunctionalInterface
public interface JdbcExceptionConverter {

    DataSourceException convert(SQLException error);
}
