package io.yak.ops.datasource2.jdbc.utils;

import io.yak.ops.datasource2.exceptions.ConnectionFailedException;
import io.yak.ops.datasource2.jdbc.config.JdbcConfig;

import org.apache.commons.dbcp2.BasicDataSource;

import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

public final class JdbcDataSourceUtils {

    private JdbcDataSourceUtils() {
    }

    public static void validatePort(int port) {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid JDBC port: " + port);
        }
    }

    public static BasicDataSource createDataSource(JdbcConfig config, Driver driver, String password,
                                                   Properties driverProperties) {
        BasicDataSource pool = new BasicDataSource();
        pool.setDriver(driver);
        pool.setUrl(config.jdbcUrl());
        pool.setUsername(config.username());
        pool.setPassword(password);
        pool.setInitialSize(0);
        pool.setMaxTotal(config.maxSize());
        pool.setMaxIdle(config.maxIdle());
        pool.setMinIdle(config.minSize());
        pool.setTimeBetweenEvictionRunsMillis(60000L);
        pool.setMaxWaitMillis(config.maxWaitMillis());
        pool.setTestOnBorrow(config.testOnBorrow());
        pool.setValidationQueryTimeout(config.timeouts().validationSeconds());
        pool.setDefaultAutoCommit(true);
        pool.setDefaultReadOnly(false);
        pool.setDefaultCatalog(config.database());
        pool.setCacheState(false);
        for (String key : driverProperties.stringPropertyNames()) {
            pool.addConnectionProperty(key, driverProperties.getProperty(key));
        }
        return pool;
    }

    public static ConnectionFailedException connectionFailure(String action, SQLException error) {
        return new ConnectionFailedException(action + " (SQLState " + error.getSQLState()
                + ", code " + error.getErrorCode() + ")", error);
    }
}
