package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

/** One connection for a JdbcWriter's serialized writes, flushes and schema changes. */
final class WriterConnection implements JdbcConnectionProvider {
    private static final long serialVersionUID = 1L;
    private final JdbcConnectionProvider provider;

    WriterConnection(JdbcConnectionProvider provider) {
        this.provider = provider;
    }

    @Override
    public Connection getConnection() {
        return provider.getConnection();
    }

    @Override
    public Properties getProperties() {
        return provider.getProperties();
    }

    @Override
    public Connection getOrEstablishConnection() throws SQLException, ClassNotFoundException {
        return provider.getOrEstablishConnection();
    }

    @Override
    public boolean isConnectionValid() throws SQLException {
        return provider.isConnectionValid();
    }

    @Override
    public Connection reestablishConnection() throws SQLException, ClassNotFoundException {
        return provider.reestablishConnection();
    }

    @Override
    public void closeConnection() {
        // Flink calls this when an individual table format closes. Other tables still need the connection.
    }

    @Override
    public void close() {
        provider.closeConnection();
    }
}
