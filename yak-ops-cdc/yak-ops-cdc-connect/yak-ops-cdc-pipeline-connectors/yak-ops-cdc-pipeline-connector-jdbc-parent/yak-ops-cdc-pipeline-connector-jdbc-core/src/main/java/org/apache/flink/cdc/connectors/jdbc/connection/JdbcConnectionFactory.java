package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;
import java.util.regex.Pattern;

/** Owns a bounded JDBC pool and opens connections with bounded retries. */
public final class JdbcConnectionFactory implements Serializable, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(JdbcConnectionFactory.class);
    private static final int RETRY_DELAY_MS = 300;
    private static final int CONNECTION_VALIDATION_TIMEOUT_SECONDS = 5;

    private static final String REWRITE_BATCHES = "rewriteBatchedStatements";
    private static final Pattern REWRITE_IN_URL =
            Pattern.compile("[?&]" + REWRITE_BATCHES + "(?:=|&|$)", Pattern.CASE_INSENSITIVE);

    private final JdbcSinkConfig sinkConfig;
    private final Properties driverProperties;
    private final int maximumPoolSize;
    private transient volatile HikariDataSource dataSource;

    public JdbcConnectionFactory(JdbcSinkConfig sinkConfig) {
        this(sinkConfig, sinkConfig.getConnectionPoolSize());
    }

    /** A serialized Sink writer never needs a second physical connection. */
    public static JdbcConnectionFactory forWriter(JdbcSinkConfig sinkConfig) {
        JdbcConnectionFactory writer = new JdbcConnectionFactory(sinkConfig, 1);
        if ("mysql".equalsIgnoreCase(sinkConfig.getDialect())
                && sinkConfig.getWriteBatchSize() != 1
                && !REWRITE_IN_URL.matcher(sinkConfig.getConnUrl()).find()
                && writer.driverProperties.keySet().stream()
                        .noneMatch(key -> REWRITE_BATCHES.equalsIgnoreCase(key.toString()))) {
            writer.driverProperties.setProperty(REWRITE_BATCHES, "true");
        }
        return writer;
    }

    private JdbcConnectionFactory(JdbcSinkConfig sinkConfig, int maximumPoolSize) {
        this.sinkConfig = sinkConfig;
        this.maximumPoolSize = maximumPoolSize;
        Properties properties = sinkConfig.getJdbcProperties();
        this.driverProperties = properties == null ? new Properties() : properties;
    }

    public Connection connect() throws SQLException {
        HikariDataSource pool = getOrCreateDataSource();
        long maxAttempts = (long) sinkConfig.getConnectMaxRetries() + 1L;
        SQLException lastFailure = null;

        for (long attempt = 1; attempt <= maxAttempts; attempt++) {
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

    /** Creates the provider shared by all tables of a Sink subtask. */
    public JdbcConnectionProvider createConnectionProvider() {
        return new PooledConnectionProvider(this, connectionProperties());
    }

    private Properties connectionProperties() {
        Properties properties = new Properties();
        properties.putAll(driverProperties);
        if (sinkConfig.getUsername() != null) {
            properties.setProperty("user", sinkConfig.getUsername());
        }
        if (sinkConfig.getPassword() != null) {
            properties.setProperty("password", sinkConfig.getPassword());
        }
        return properties;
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
                "jdbc-"
                        + sinkConfig.getHostname()
                        + "-"
                        + sinkConfig.getPort()
                        + "-"
                        + Integer.toHexString(sinkConfig.getConnUrl().hashCode())
                        + "-"
                        + Integer.toHexString(System.identityHashCode(this)));
        config.setJdbcUrl(sinkConfig.getConnUrl());
        config.setUsername(sinkConfig.getUsername());
        config.setPassword(sinkConfig.getPassword());
        config.setMinimumIdle(0);
        config.setMaximumPoolSize(maximumPoolSize);
        config.setConnectionTimeout(sinkConfig.getConnectTimeout().toMillis());
        if (sinkConfig.getDriverClassName() != null
                && !sinkConfig.getDriverClassName().isBlank()) {
            config.setDriverClassName(sinkConfig.getDriverClassName());
        }

        if (sinkConfig.getServerTimeZone() != null) {
            config.addDataSourceProperty("serverTimezone", sinkConfig.getServerTimeZone());
        }
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        driverProperties.forEach(
                (key, value) -> config.addDataSourceProperty(key.toString(), value));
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

    private static final class PooledConnectionProvider implements JdbcConnectionProvider {
        private static final long serialVersionUID = 1L;

        private final JdbcConnectionFactory connectionFactory;
        private final Properties properties;
        private transient Connection connection;

        private PooledConnectionProvider(
                JdbcConnectionFactory connectionFactory, Properties properties) {
            this.connectionFactory = connectionFactory;
            this.properties = properties;
        }

        @Override
        public Connection getConnection() {
            return connection;
        }

        @Override
        public Properties getProperties() {
            Properties copy = new Properties();
            copy.putAll(properties);
            return copy;
        }

        @Override
        public boolean isConnectionValid() throws SQLException {
            return connection != null
                    && !connection.isClosed()
                    && connection.isValid(CONNECTION_VALIDATION_TIMEOUT_SECONDS);
        }

        @Override
        public Connection getOrEstablishConnection() throws SQLException {
            if (isConnectionValid()) {
                return connection;
            }
            closeConnection();
            connection = connectionFactory.connect();
            return connection;
        }

        @Override
        public void closeConnection() {
            Connection current = connection;
            connection = null;
            if (current != null) {
                try {
                    current.close();
                } catch (SQLException exception) {
                    LOG.warn("Failed to return JDBC connection to pool", exception);
                }
            }
        }

        @Override
        public Connection reestablishConnection() throws SQLException {
            closeConnection();
            return getOrEstablishConnection();
        }
    }
}
