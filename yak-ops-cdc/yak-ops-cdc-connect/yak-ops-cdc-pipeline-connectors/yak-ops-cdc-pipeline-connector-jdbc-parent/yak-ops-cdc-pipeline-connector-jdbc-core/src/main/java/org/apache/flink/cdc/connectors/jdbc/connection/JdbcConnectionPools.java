package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/** Owns shared Hikari pools for JDBC catalog connections. */
public final class JdbcConnectionPools implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcConnectionPools.class);

    private static JdbcConnectionPools instance;
    private final Map<ConnectionPoolId, HikariDataSource> pools = new HashMap<>();

    private JdbcConnectionPools() {}

    public static synchronized JdbcConnectionPools getInstance() {
        if (instance == null) {
            instance = new JdbcConnectionPools();
        }
        return instance;
    }

    public HikariDataSource getOrCreateConnectionPool(
            ConnectionPoolId poolId, JdbcSinkConfig sinkConfig) {
        synchronized (pools) {
            HikariDataSource existing = pools.get(poolId);
            if (existing != null && !existing.isClosed()) {
                return existing;
            }
            if (existing != null) {
                pools.remove(poolId);
            }
            LOG.info("Create JDBC connection pool {}", poolId);
            HikariDataSource created = JdbcConnectionPoolFactory.createPooledDataSource(sinkConfig);
            pools.put(poolId, created);
            return created;
        }
    }

    @Override
    public void close() {
        synchronized (pools) {
            pools.values().forEach(HikariDataSource::close);
            pools.clear();
        }
    }
}
