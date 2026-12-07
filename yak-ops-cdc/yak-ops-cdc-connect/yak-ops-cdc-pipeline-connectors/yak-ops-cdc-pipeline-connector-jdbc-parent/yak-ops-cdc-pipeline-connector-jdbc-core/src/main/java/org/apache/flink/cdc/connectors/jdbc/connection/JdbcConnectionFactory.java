package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.SQLException;

/** Opens JDBC connections from the shared catalog connection pool. */
public class JdbcConnectionFactory implements Serializable {
    private static final Logger LOG = LoggerFactory.getLogger(JdbcConnectionFactory.class);

    private final JdbcSinkConfig sinkConfig;

    public JdbcConnectionFactory(JdbcSinkConfig sinkConfig) {
        this.sinkConfig = sinkConfig;
    }

    public Connection connect() throws SQLException {
        int maxAttempts = Math.max(1, sinkConfig.getConnectMaxRetries());
        ConnectionPoolId poolId =
                JdbcConnectionPoolFactory.getPoolId(
                        sinkConfig, JdbcConnectionPoolFactory.class.getName());
        HikariDataSource dataSource =
                JdbcConnectionPools.getInstance().getOrCreateConnectionPool(poolId, sinkConfig);

        SQLException lastFailure = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return dataSource.getConnection();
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
                    Thread.sleep(300);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failure.addSuppressed(interrupted);
                    throw failure;
                }
            }
        }
        throw lastFailure;
    }
}
