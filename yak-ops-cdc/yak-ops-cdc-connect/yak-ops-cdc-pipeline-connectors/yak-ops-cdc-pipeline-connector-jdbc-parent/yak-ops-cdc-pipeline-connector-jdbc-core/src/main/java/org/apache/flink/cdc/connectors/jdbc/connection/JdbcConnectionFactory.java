package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.SQLException;

/** Owns the catalog's JDBC pool and opens connections with bounded retries. */
public final class JdbcConnectionFactory implements Serializable, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(JdbcConnectionFactory.class);
    private static final int RETRY_DELAY_MS = 300;

    private final JdbcSinkConfig sinkConfig;
    private transient volatile HikariDataSource dataSource;

    public JdbcConnectionFactory(JdbcSinkConfig sinkConfig) {
        this.sinkConfig = sinkConfig;
    }

    public Connection connect() throws SQLException {
        HikariDataSource pool = getOrCreateDataSource();
        int maxAttempts = Math.max(1, sinkConfig.getConnectMaxRetries());
        SQLException lastFailure = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return pool.getConnection();
            } catch (SQLException failure) {
                lastFailure = failure;
                if (attempt == maxAttempts) {
                    break;
                }
                LOG.warn(
                        "JDBC connection attempt {}/{} failed; retrying",
                        attempt,
                        maxAttempts,
                        failure);
                try {
                    Thread.sleep(RETRY_DELAY_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failure.addSuppressed(interrupted);
                    throw failure;
                }
            }
        }
        throw lastFailure;
    }

    private HikariDataSource getOrCreateDataSource() {
        HikariDataSource current = dataSource;
        if (current != null && !current.isClosed()) {
            return current;
        }
        synchronized (this) {
            current = dataSource;
            if (current == null || current.isClosed()) {
                dataSource = createDataSource();
            }
            return dataSource;
        }
    }

    private HikariDataSource createDataSource() {
        HikariConfig config = new HikariConfig();
        config.setPoolName(
                "jdbc-catalog-"
                        + sinkConfig.getHostname()
                        + ":"
                        + sinkConfig.getPort()
                        + "-"
                        + Integer.toHexString(sinkConfig.getConnUrl().hashCode()));
        config.setJdbcUrl(sinkConfig.getConnUrl());
        config.setUsername(sinkConfig.getUsername());
        config.setPassword(sinkConfig.getPassword());
        config.setMinimumIdle(1);
        config.setMaximumPoolSize(sinkConfig.getConnectionPoolSize());
        config.setConnectionTimeout(sinkConfig.getConnectTimeout().toMillis());
        config.setDriverClassName(sinkConfig.getDriverClassName());

        if (sinkConfig.getServerTimeZone() != null) {
            config.addDataSourceProperty("serverTimezone", sinkConfig.getServerTimeZone());
        }
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        if (sinkConfig.getJdbcProperties() != null) {
            sinkConfig.getJdbcProperties().forEach(
                    (key, value) -> config.addDataSourceProperty(key.toString(), value));
        }
        return new HikariDataSource(config);
    }

    @Override
    public void close() {
        synchronized (this) {
            HikariDataSource current = dataSource;
            dataSource = null;
            if (current != null && !current.isClosed()) {
                current.close();
            }
        }
    }
}
