package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.net.URI;

/** Creates pooled JDBC data sources and their reuse identifiers. */
public final class JdbcConnectionPoolFactory {

    public static final String CONNECTION_POOL_PREFIX = "connection-pool-";
    public static final String SERVER_TIMEZONE_KEY = "serverTimezone";
    public static final int MINIMUM_POOL_SIZE = 1;

    private JdbcConnectionPoolFactory() {}

    public static HikariDataSource createPooledDataSource(JdbcSinkConfig sinkConfig) {
        HikariConfig config = new HikariConfig();
        String hostName = sinkConfig.getHostname();
        int port = sinkConfig.getPort();

        config.setPoolName(CONNECTION_POOL_PREFIX + hostName + ":" + port);
        config.setJdbcUrl(sinkConfig.getConnUrl());
        config.setUsername(sinkConfig.getUsername());
        config.setPassword(sinkConfig.getPassword());
        config.setMinimumIdle(MINIMUM_POOL_SIZE);
        config.setMaximumPoolSize(sinkConfig.getConnectionPoolSize());
        config.setConnectionTimeout(sinkConfig.getConnectTimeout().toMillis());
        config.setDriverClassName(sinkConfig.getDriverClassName());

        if (sinkConfig.getServerTimeZone() != null) {
            config.addDataSourceProperty(SERVER_TIMEZONE_KEY, sinkConfig.getServerTimeZone());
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

    public static ConnectionPoolId getPoolId(
            JdbcSinkConfig sinkConfig, String dataSourcePoolFactoryIdentifier) {
        return new ConnectionPoolId(
                sinkConfig.getHostname(),
                sinkConfig.getPort(),
                sinkConfig.getUsername(),
                databaseFromUrl(sinkConfig.getConnUrl()),
                dataSourcePoolFactoryIdentifier);
    }

    private static String databaseFromUrl(String jdbcUrl) {
        try {
            String path = URI.create(jdbcUrl.substring("jdbc:".length())).getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                return null;
            }
            return path.startsWith("/") ? path.substring(1) : path;
        } catch (IllegalArgumentException exception) {
            // Keep otherwise valid vendor URLs isolated when they do not follow URI syntax.
            return jdbcUrl;
        }
    }
}
