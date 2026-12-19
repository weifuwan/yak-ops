package org.apache.flink.cdc.connectors.jdbc.config;

import org.apache.flink.cdc.common.utils.Preconditions;
import org.apache.flink.cdc.connectors.jdbc.options.JdbcSinkOptions;

import java.io.Serializable;
import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import java.util.Properties;

/** Generic configuration class for JDBC-like sinks. */
public class JdbcSinkConfig implements Serializable {
    private final String connUrl;
    private final String username;
    private final String password;
    private final String driverClassName;
    private final String serverTimeZone;
    private final Duration connectTimeout;
    private final int connectMaxRetries;
    private final int connectionPoolSize;
    private final long writeBatchIntervalMs;
    private final int writeBatchSize;
    private final int writeMaxOpenTables;
    private final int writeMaxRetries;
    private final Properties jdbcProperties;

    private final String dialect;
    private final String hostname;
    private final int port;

    protected JdbcSinkConfig(Builder builder) {
        this.connUrl = builder.connUrl;
        this.username = builder.username;
        this.password = builder.password;
        this.driverClassName = builder.driverClassName;
        this.serverTimeZone = builder.serverTimeZone;
        this.connectTimeout = builder.connectTimeout;
        this.connectMaxRetries = builder.connectMaxRetries;
        this.connectionPoolSize = builder.connectionPoolSize;
        this.writeBatchIntervalMs = builder.writeBatchIntervalMs;
        this.writeBatchSize = builder.writeBatchSize;
        this.writeMaxOpenTables = builder.writeMaxOpenTables;
        this.writeMaxRetries = builder.writeMaxRetries;
        this.jdbcProperties = copyProperties(builder.jdbcProperties);

        Preconditions.checkArgument(
                connUrl != null && connUrl.startsWith("jdbc:"),
                "JDBC connection string should start with `jdbc:`.");

        URI uri = URI.create(connUrl.substring(5));
        this.dialect = uri.getScheme();
        this.hostname = uri.getHost();
        this.port = uri.getPort();
    }

    /** Builder class for JDBC Sink Config. */
    public static class Builder {
        private String connUrl;
        private String username;
        private String password;
        private String driverClassName;
        private String serverTimeZone;
        private Duration connectTimeout = JdbcSinkOptions.CONNECT_TIMEOUT.defaultValue();
        private int connectMaxRetries = JdbcSinkOptions.CONNECT_MAX_RETRIES.defaultValue();
        private int connectionPoolSize = JdbcSinkOptions.CONNECTION_POOL_SIZE.defaultValue();
        private long writeBatchIntervalMs = JdbcSinkOptions.WRITE_BATCH_INTERVAL_MS.defaultValue();
        private int writeBatchSize = JdbcSinkOptions.WRITE_BATCH_SIZE.defaultValue();
        private int writeMaxOpenTables = JdbcSinkOptions.WRITE_MAX_OPEN_TABLES.defaultValue();
        private int writeMaxRetries = JdbcSinkOptions.WRITE_MAX_RETRIES.defaultValue();
        private Properties jdbcProperties;

        public Builder connUrl(String connUrl) {
            this.connUrl = connUrl;
            return this;
        }

        public Builder username(String username) {
            this.username = username;
            return this;
        }

        public Builder password(String password) {
            this.password = password;
            return this;
        }

        public Builder driverClassName(String driverClassName) {
            this.driverClassName = driverClassName;
            return this;
        }

        public Builder serverTimeZone(String serverTimeZone) {
            this.serverTimeZone = serverTimeZone;
            return this;
        }

        public Builder connectTimeout(Duration connectTimeout) {
            JdbcSinkOptions.CONNECT_TIMEOUT.validateValue(connectTimeout);
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder connectMaxRetries(int connectMaxRetries) {
            JdbcSinkOptions.CONNECT_MAX_RETRIES.validateValue(connectMaxRetries);
            this.connectMaxRetries = connectMaxRetries;
            return this;
        }

        public Builder connectionPoolSize(int connectionPoolSize) {
            JdbcSinkOptions.CONNECTION_POOL_SIZE.validateValue(connectionPoolSize);
            this.connectionPoolSize = connectionPoolSize;
            return this;
        }

        public Builder writeBatchIntervalMs(long writeBatchIntervalMs) {
            JdbcSinkOptions.WRITE_BATCH_INTERVAL_MS.validateValue(writeBatchIntervalMs);
            this.writeBatchIntervalMs = writeBatchIntervalMs;
            return this;
        }

        public Builder writeBatchSize(int writeBatchSize) {
            JdbcSinkOptions.WRITE_BATCH_SIZE.validateValue(writeBatchSize);
            this.writeBatchSize = writeBatchSize;
            return this;
        }

        public Builder writeMaxOpenTables(int writeMaxOpenTables) {
            JdbcSinkOptions.WRITE_MAX_OPEN_TABLES.validateValue(writeMaxOpenTables);
            this.writeMaxOpenTables = writeMaxOpenTables;
            return this;
        }

        public Builder writeMaxRetries(int writeMaxRetries) {
            JdbcSinkOptions.WRITE_MAX_RETRIES.validateValue(writeMaxRetries);
            this.writeMaxRetries = writeMaxRetries;
            return this;
        }

        public Builder jdbcProperties(Properties jdbcProperties) {
            this.jdbcProperties = copyProperties(jdbcProperties);
            return this;
        }

        public JdbcSinkConfig build() {
            return new JdbcSinkConfig(this);
        }
    }

    private static Properties copyProperties(Properties source) {
        if (source == null) {
            return null;
        }
        Properties copy = new Properties();
        copy.putAll(source);
        return copy;
    }

    public String getConnUrl() {
        return connUrl;
    }

    public String getDialect() {
        return dialect;
    }

    public String getHostname() {
        return hostname;
    }

    public int getPort() {
        return port;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public String getDriverClassName() {
        return driverClassName;
    }

    public String getServerTimeZone() {
        return serverTimeZone;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public int getConnectMaxRetries() {
        return connectMaxRetries;
    }

    public int getConnectionPoolSize() {
        return connectionPoolSize;
    }

    public long getWriteBatchIntervalMs() {
        return writeBatchIntervalMs;
    }

    public int getWriteBatchSize() {
        return writeBatchSize;
    }

    public int getWriteMaxOpenTables() {
        return writeMaxOpenTables;
    }

    public int getWriteMaxRetries() {
        return writeMaxRetries;
    }

    public Properties getJdbcProperties() {
        return copyProperties(jdbcProperties);
    }

    @Override
    public final boolean equals(Object o) {
        if (!(o instanceof JdbcSinkConfig)) {
            return false;
        }

        JdbcSinkConfig that = (JdbcSinkConfig) o;
        return connectMaxRetries == that.connectMaxRetries
                && connectionPoolSize == that.connectionPoolSize
                && writeBatchIntervalMs == that.writeBatchIntervalMs
                && writeBatchSize == that.writeBatchSize
                && writeMaxOpenTables == that.writeMaxOpenTables
                && writeMaxRetries == that.writeMaxRetries
                && port == that.port
                && connUrl.equals(that.connUrl)
                && Objects.equals(username, that.username)
                && Objects.equals(password, that.password)
                && Objects.equals(driverClassName, that.driverClassName)
                && Objects.equals(serverTimeZone, that.serverTimeZone)
                && Objects.equals(connectTimeout, that.connectTimeout)
                && Objects.equals(jdbcProperties, that.jdbcProperties)
                && Objects.equals(dialect, that.dialect)
                && Objects.equals(hostname, that.hostname);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                connUrl,
                username,
                password,
                driverClassName,
                serverTimeZone,
                connectTimeout,
                connectMaxRetries,
                connectionPoolSize,
                writeBatchIntervalMs,
                writeBatchSize,
                writeMaxOpenTables,
                writeMaxRetries,
                jdbcProperties,
                dialect,
                hostname,
                port);
    }
}
