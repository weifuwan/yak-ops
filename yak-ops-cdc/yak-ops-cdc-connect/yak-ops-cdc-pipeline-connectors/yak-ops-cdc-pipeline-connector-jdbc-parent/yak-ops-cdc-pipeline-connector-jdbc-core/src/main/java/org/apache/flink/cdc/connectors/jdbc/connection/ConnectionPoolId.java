package org.apache.flink.cdc.connectors.jdbc.connection;

import javax.annotation.Nullable;

import java.io.Serializable;
import java.util.Objects;

/** Identifies a JDBC pool by endpoint, database, user and provider. */
public final class ConnectionPoolId implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String host;
    private final int port;
    private final String username;
    @Nullable private final String database;
    private final String dataSourcePoolFactoryIdentifier;

    public ConnectionPoolId(
            String host,
            int port,
            String username,
            @Nullable String database,
            String dataSourcePoolFactoryIdentifier) {
        this.host = host;
        this.port = port;
        this.username = username;
        this.database = database;
        this.dataSourcePoolFactoryIdentifier = dataSourcePoolFactoryIdentifier;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ConnectionPoolId)) {
            return false;
        }
        ConnectionPoolId that = (ConnectionPoolId) other;
        return port == that.port
                && Objects.equals(host, that.host)
                && Objects.equals(username, that.username)
                && Objects.equals(database, that.database)
                && Objects.equals(
                        dataSourcePoolFactoryIdentifier, that.dataSourcePoolFactoryIdentifier);
    }

    @Override
    public int hashCode() {
        return Objects.hash(host, port, username, database, dataSourcePoolFactoryIdentifier);
    }

    @Override
    public String toString() {
        return username
                + '@'
                + host
                + ':'
                + port
                + (database == null ? "" : "/" + database)
                + ", dataSourcePoolFactoryIdentifier="
                + dataSourcePoolFactoryIdentifier;
    }

    @Nullable
    public String getDatabase() {
        return database;
    }

    public String getDataSourcePoolFactoryIdentifier() {
        return dataSourcePoolFactoryIdentifier;
    }
}
