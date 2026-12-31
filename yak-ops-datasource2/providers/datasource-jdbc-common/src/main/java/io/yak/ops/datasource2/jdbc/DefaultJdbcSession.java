package io.yak.ops.datasource2.jdbc;

import io.yak.ops.datasource2.exceptions.DataSourceException;
import io.yak.ops.datasource2.jdbc.utils.JdbcDataSourceUtils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

final class DefaultJdbcSession implements JdbcSession {

    private final Connection connection;
    private final ConnectionReturn returnConnection;
    private final Runnable release;
    private final AtomicBoolean closed = new AtomicBoolean();

    DefaultJdbcSession(Connection connection, ConnectionReturn returnConnection, Runnable release) {
        this.connection = connection;
        this.returnConnection = returnConnection;
        this.release = release;
    }

    @Override
    public Connection connection() {
        if (closed.get()) {
            throw new IllegalStateException("JDBC session is closed");
        }
        return connection;
    }

    @Override
    public List<Map<String, Object>> query(String sql, List<?> parameters) {
        try (PreparedStatement statement = connection().prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet results = statement.executeQuery()) {
                ResultSetMetaData metadata = results.getMetaData();
                String[] labels = new String[metadata.getColumnCount()];
                Set<String> unique = new HashSet<>();
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = metadata.getColumnLabel(i + 1);
                    if (!unique.add(labels[i])) {
                        throw new DataSourceException("Duplicate column label, specify distinct SQL aliases");
                    }
                }
                List<Map<String, Object>> rows = new ArrayList<>();
                while (results.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 0; i < labels.length; i++) {
                        row.put(labels[i], results.getObject(i + 1));
                    }
                    rows.add(row);
                }
                return rows;
            }
        } catch (SQLException e) {
            throw sqlFailure("query", e);
        }
    }

    @Override
    public long executeUpdate(String sql, List<?> parameters) {
        try (PreparedStatement statement = connection().prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeLargeUpdate();
        } catch (SQLException e) {
            throw sqlFailure("update", e);
        }
    }

    private static void bind(PreparedStatement statement, List<?> parameters) throws SQLException {
        int index = 1;
        for (Object parameter : parameters) {
            statement.setObject(index++, parameter);
        }
    }

    private static DataSourceException sqlFailure(String action, SQLException error) {
        return new DataSourceException("JDBC " + action + " failed (SQLState " + error.getSQLState()
                + ", code " + error.getErrorCode() + ")", error);
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            try {
                returnConnection.accept(connection);
            } catch (SQLException e) {
                throw JdbcDataSourceUtils.connectionFailure("Cannot release JDBC connection", e);
            } finally {
                release.run();
            }
        }
    }

    @FunctionalInterface
    interface ConnectionReturn {

        void accept(Connection connection) throws SQLException;
    }
}
