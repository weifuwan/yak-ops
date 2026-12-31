package io.yak.ops.datasource2.doris.converter;

import io.yak.ops.datasource2.exceptions.DataSourceException;
import io.yak.ops.datasource2.jdbc.converter.JdbcExceptionConverter;

import java.sql.SQLException;

public final class DorisExceptionConverter implements JdbcExceptionConverter {

    @Override
    public DataSourceException convert(SQLException error) {
        return new DataSourceException("Doris JDBC error " + error.getErrorCode(), error);
    }
}
