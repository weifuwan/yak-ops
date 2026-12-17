package org.apache.flink.cdc.connectors.jdbc.config;

import org.apache.flink.cdc.common.utils.Preconditions;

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
    private final String defaultValueFailurePolicy;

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
        this.defaultValueFailurePolicy = builder.defaultValueFailurePolicy;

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
        private Duration connectTimeout = Duration.ofSeconds(30);
        private int connectMaxRetries = 3;
        private int connectionPoolSize = 20;
        private long writeBatchIntervalMs = 1000L;
        private int writeBatchSize = 512;
        private int writeMaxOpenTables = 32;
        private int writeMaxRetries = 3;
        private Properties jdbcProperties;
        private String defaultValueFailurePolicy = "FAIL";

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
            Preconditions.checkArgument(
                    connectTimeout != null && connectTimeout.toMillis() >= 250,
                    "connect.timeout must be at least 250ms");
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder connectMaxRetries(int connectMaxRetries) {
            Preconditions.checkArgument(connectMaxRetries >= 0, "connect.max-retries must not be negative");
            this.connectMaxRetries = connectMaxRetries;
            return this;
        }

        public Builder connectionPoolSize(int connectionPoolSize) {
            Preconditions.checkArgument(connectionPoolSize > 0, "connection.pool.size must be positive");
            this.connectionPoolSize = connectionPoolSize;
            return this;
        }

        public Builder writeBatchIntervalMs(long writeBatchIntervalMs) {
            Preconditions.checkArgument(
                    writeBatchIntervalMs >= 0, "write.batch.interval.ms must not be negative");
            this.writeBatchIntervalMs = writeBatchIntervalMs;
            return this;
        }

        public Builder writeBatchSize(int writeBatchSize) {
            Preconditions.checkArgument(writeBatchSize >= 0, "write.batch.size must not be negative");
            this.writeBatchSize = writeBatchSize;
            return this;
        }

        public Builder writeMaxOpenTables(int writeMaxOpenTables) {
            Preconditions.checkArgument(
                    writeMaxOpenTables > 0, "write.max-open-tables must be positive");
            this.writeMaxOpenTables = writeMaxOpenTables;
            return this;
        }

        public Builder writeMaxRetries(int writeMaxRetries) {
            Preconditions.checkArgument(writeMaxRetries >= 0, "write.max-retries must not be negative");
            this.writeMaxRetries = writeMaxRetries;
            return this;
        }

        public Builder jdbcProperties(Properties jdbcProperties) {
            this.jdbcProperties = copyProperties(jdbcProperties);
            return this;
        }

        public Builder defaultValueFailurePolicy(String policy) {
            Preconditions.checkArgument(
                    "FAIL".equalsIgnoreCase(policy) || "OMIT_WITH_WARNING".equalsIgnoreCase(policy),
                    "default-value.failure-policy must be FAIL or OMIT_WITH_WARNING");
            this.defaultValueFailurePolicy = policy.toUpperCase(java.util.Locale.ROOT);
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

    public String getDefaultValueFailurePolicy() {
        return defaultValueFailurePolicy;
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
                && Objects.equals(defaultValueFailurePolicy, that.defaultValueFailurePolicy)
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
                defaultValueFailurePolicy,
                dialect,
                hostname,
                port);
    }
}
