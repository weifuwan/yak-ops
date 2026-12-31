package io.yak.ops.datasource2.jdbc;

import static io.yak.ops.datasource2.jdbc.JdbcDataSourcePropertiesMetadata.PASSWORD;
import static io.yak.ops.datasource2.jdbc.utils.JdbcDataSourceUtils.connectionFailure;

import io.yak.ops.datasource2.connector.DataSourceInfo;
import io.yak.ops.datasource2.connector.DataSourceOperations;
import io.yak.ops.datasource2.credential.CredentialManager;
import io.yak.ops.datasource2.exceptions.ConnectionFailedException;
import io.yak.ops.datasource2.exceptions.UnsupportedCapabilityException;
import io.yak.ops.datasource2.jdbc.config.JdbcConfig;
import io.yak.ops.datasource2.jdbc.utils.JdbcDataSourceUtils;
import io.yak.ops.datasource2.session.DataSourceSession;
import io.yak.ops.datasource2.session.SqlSession;

import org.apache.commons.dbcp2.BasicDataSource;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/** One lazily started pool per configured source, shared by that source's sessions. */
public abstract class JdbcDataSourceOperations implements DataSourceOperations {

    private final JdbcDataSource provider;
    private JdbcConfig config;
    private volatile BasicDataSource pool;
    private boolean closed;

    protected JdbcDataSourceOperations(JdbcDataSource provider) {
        this.provider = provider;
    }

    protected abstract Driver newDriver() throws SQLException;

    protected abstract String jdbcUrl(String host, int port, String database);

    protected abstract Properties connectionProperties(JdbcConfig settings, boolean probe);

    @Override
    public final synchronized void initialize(DataSourceInfo info, CredentialManager credentials) {
        if (closed || pool != null) {
            throw new IllegalStateException("JDBC runtime already initialized or closed");
        }
        if (!provider.shortName().equals(info.source().provider()) || !info.source().enabled()) {
            throw new IllegalArgumentException("Unavailable or mismatched JDBC provider");
        }
        Map<String, String> properties = provider.propertiesMetadata()
                .validate(info.properties(), info.credentialReferences());
        try {
            Driver driver = newDriver();
            config = new JdbcConfig(properties, driver.getClass().getName(), this::jdbcUrl);
            if (!driver.acceptsURL(config.jdbcUrl())) {
                throw new IllegalArgumentException("Incompatible JDBC driver: " + config.driverClassName());
            }
            String password = properties.remove(PASSWORD);
            String reference = info.credentialReferences().get(PASSWORD);
            if (reference != null) {
                char[] secret = credentials.resolve(info.source().projectCode(), info.source().id(), reference);
                if (secret == null) {
                    throw new ConnectionFailedException("JDBC credential is unavailable");
                }
                try {
                    password = new String(secret);
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }
            pool = JdbcDataSourceUtils.createDataSource(config, driver, password, connectionProperties(config, false));
        } catch (SQLException e) {
            throw connectionFailure("Cannot initialize JDBC driver", e);
        }
    }

    @Override
    public final void validateOnCreate() {
        BasicDataSource current = dataSource();
        if (config.verifyOnCreate()) {
            probe(current, false);
        }
    }

    @Override
    public final void testConnection() {
        probe(dataSource(), true);
    }

    /** A failed probe cannot poison the application pool or leave a connection checked out. */
    private void probe(BasicDataSource current, boolean explicitTest) {
        Properties properties = connectionProperties(config, true);
        properties.setProperty("user", current.getUsername());
        if (current.getPassword() != null) {
            properties.setProperty("password", current.getPassword());
        }
        try (Connection connection = current.getDriver().connect(config.jdbcUrl(), properties)) {
            if (connection == null || !connection.isValid(config.timeouts().validationSeconds())) {
                throw new ConnectionFailedException("JDBC connection validation failed");
            }
            if (explicitTest) {
                checkAccess(connection);
            }
        } catch (SQLException e) {
            throw connectionFailure("JDBC connection validation failed", e);
        } finally {
            properties.clear();
        }
    }

    protected void checkAccess(Connection connection) throws SQLException {
        connection.getMetaData().getDatabaseProductName();
    }

    public final JdbcSession openJdbcSession() {
        return openSession(JdbcSession.class);
    }

    @Override
    public final <S extends DataSourceSession> S openSession(Class<S> type, Runnable release) {
        if (type != JdbcSession.class && type != SqlSession.class && type != DataSourceSession.class) {
            throw new UnsupportedCapabilityException("Unsupported JDBC session type");
        }
        Objects.requireNonNull(release, "release");
        BasicDataSource current = dataSource();
        try {
            return type.cast(new DefaultJdbcSession(current.getConnection(),
                    connection -> returnConnection(current, connection), release));
        } catch (SQLException e) {
            throw connectionFailure("Cannot borrow JDBC connection", e);
        }
    }

    private void returnConnection(BasicDataSource current, Connection connection) throws SQLException {
        if (connection.isClosed()) {
            return;
        }
        boolean reusable;
        try {
            if (!connection.getAutoCommit()) {
                connection.rollback();
            }
            reusable = resetConnection(connection, config);
        } catch (SQLException | RuntimeException e) {
            try {
                current.invalidateConnection(connection);
            } catch (RuntimeException invalidation) {
                e.addSuppressed(invalidation);
            }
            throw e;
        }
        if (reusable) {
            connection.close();
        } else {
            current.invalidateConnection(connection);
        }
    }

    /** Return false when a provider cannot safely restore the original session state. */
    protected abstract boolean resetConnection(Connection connection, JdbcConfig settings) throws SQLException;

    private BasicDataSource dataSource() {
        BasicDataSource current = pool;
        if (current == null) {
            throw new IllegalStateException("JDBC runtime not initialized or already closed");
        }
        return current;
    }

    @Override
    public final synchronized void close() {
        closed = true;
        BasicDataSource current = pool;
        pool = null;
        if (current != null) {
            try {
                current.close();
            } catch (SQLException e) {
                throw connectionFailure("Cannot close JDBC pool", e);
            }
        }
    }
}
