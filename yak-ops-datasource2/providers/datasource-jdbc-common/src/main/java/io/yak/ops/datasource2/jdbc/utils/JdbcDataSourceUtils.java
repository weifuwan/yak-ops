package io.yak.ops.datasource2.jdbc.utils;

public final class JdbcDataSourceUtils {

    private JdbcDataSourceUtils() {
    }

    public static void validatePort(int port) {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid JDBC port: " + port);
        }
    }
}
