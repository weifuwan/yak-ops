package io.yak.ops.datasource2.jdbc.config;

import io.yak.ops.datasource2.jdbc.JdbcDataSourcePropertiesMetadata;
import io.yak.ops.datasource2.jdbc.utils.JdbcConnectionTimeouts;
import io.yak.ops.datasource2.jdbc.utils.JdbcDataSourceUtils;

import java.util.Map;

import lombok.Getter;
import lombok.experimental.Accessors;

/** Parsed JDBC settings. The plugin supplies the URL and driver, never a user-selected class. */
@Getter
@Accessors(fluent = true)
public final class JdbcConfig {

    private final String jdbcUrl;
    private final String driverClassName;
    private final String username;
    private final String database;
    private final int minSize;
    private final int maxSize;
    private final int maxIdle;
    private final int maxWaitMillis;
    private final boolean testOnBorrow;
    private final boolean verifyOnCreate;
    private final JdbcConnectionTimeouts timeouts;

    public JdbcConfig(Map<String, String> properties, String driverClassName, UrlBuilder urls) {
        this.driverClassName = driverClassName;
        String host = properties.get(JdbcDataSourcePropertiesMetadata.HOST).trim();
        int port = integer(properties, JdbcDataSourcePropertiesMetadata.PORT, 1);
        JdbcDataSourceUtils.validatePort(port);
        String db = properties.get(JdbcDataSourcePropertiesMetadata.DATABASE);
        this.database = db == null || db.trim().isEmpty() ? null : db;
        this.jdbcUrl = urls.build(host, port, database);
        this.username = properties.get(JdbcDataSourcePropertiesMetadata.USERNAME);
        this.minSize = integer(properties, JdbcDataSourcePropertiesMetadata.MIN_SIZE, 0);
        this.maxSize = integer(properties, JdbcDataSourcePropertiesMetadata.MAX_SIZE, 1);
        this.maxIdle = Math.min(maxSize, integer(properties, JdbcDataSourcePropertiesMetadata.MAX_IDLE, 0));
        if (minSize > maxIdle) {
            throw new IllegalArgumentException("Minimum idle connections exceed the idle or total pool limit");
        }
        this.maxWaitMillis = integer(properties, JdbcDataSourcePropertiesMetadata.MAX_WAIT, 1);
        this.testOnBorrow = bool(properties, JdbcDataSourcePropertiesMetadata.TEST_ON_BORROW);
        this.verifyOnCreate = bool(properties, JdbcDataSourcePropertiesMetadata.VERIFY_ON_CREATE);
        this.timeouts = new JdbcConnectionTimeouts(
                integer(properties, JdbcDataSourcePropertiesMetadata.CONNECT_TIMEOUT, 1),
                integer(properties, JdbcDataSourcePropertiesMetadata.SOCKET_TIMEOUT, 0));
    }

    private static int integer(Map<String, String> properties, String key, int minimum) {
        int value;
        try {
            value = Integer.parseInt(properties.get(key));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer for " + key);
        }
        if (value < minimum) {
            throw new IllegalArgumentException(key + " must be at least " + minimum);
        }
        return value;
    }

    private static boolean bool(Map<String, String> properties, String key) {
        String value = properties.get(key);
        if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
            throw new IllegalArgumentException("Invalid boolean for " + key);
        }
        return Boolean.parseBoolean(value);
    }

    @FunctionalInterface
    public interface UrlBuilder {

        String build(String host, int port, String database);
    }
}
