package io.yak.ops.datasource2.mysql;

import io.yak.ops.datasource2.jdbc.JdbcDataSourceOperations;
import io.yak.ops.datasource2.jdbc.config.JdbcConfig;
import io.yak.ops.datasource2.jdbc.utils.JdbcConnectionTimeouts;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;

import com.mysql.cj.jdbc.JdbcConnection;
import com.mysql.cj.jdbc.NonRegisteringDriver;

public final class MySQLDataSourceOperations extends JdbcDataSourceOperations {

    MySQLDataSourceOperations(MySQLDataSource provider) {
        super(provider);
    }

    @Override
    protected Driver newDriver() throws SQLException {
        Driver driver = new NonRegisteringDriver();
        if (driver.getMajorVersion() < 8) {
            throw new IllegalArgumentException("MySQL Connector/J 8 or later is required");
        }
        return driver;
    }

    @Override
    protected String jdbcUrl(String host, int port, String database) {
        String address = host;
        if (host.indexOf(':') >= 0) {
            address = host.startsWith("[") ? host : "[" + host + "]";
            if (!address.matches("\\[[0-9a-fA-F:.]+\\]") || URI.create("mysql://" + address).getHost() == null) {
                throw new IllegalArgumentException("Invalid MySQL IPv6 address");
            }
        } else if (!host.matches("[a-zA-Z0-9_][a-zA-Z0-9._-]*")) {
            throw new IllegalArgumentException("Invalid MySQL host");
        }
        String url = "jdbc:mysql://" + address + ":" + port + "/";
        if (database == null) {
            return url;
        }
        if (!database.equals(database.trim()) || database.indexOf('/') >= 0 || database.indexOf('\\') >= 0
                || database.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid MySQL database");
        }
        try {
            return url + URLEncoder.encode(database, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    protected Properties connectionProperties(JdbcConfig settings, boolean probe) {
        JdbcConnectionTimeouts timeouts = settings.timeouts();
        Properties properties = new Properties();
        properties.setProperty("connectTimeout", Long.toString(timeouts.connectTimeout().toMillis()));
        properties.setProperty("socketTimeout", Long.toString(
                (probe ? timeouts.probeTimeout() : timeouts.socketTimeout()).toMillis()));
        properties.setProperty("allowLoadLocalInfile", "false");
        properties.setProperty("allowUrlInLocalInfile", "false");
        properties.setProperty("autoDeserialize", "false");
        properties.setProperty("allowMultiQueries", "false");
        return properties;
    }

    @Override
    protected void checkAccess(Connection connection) throws SQLException {
        try (ResultSet catalogs = connection.getMetaData().getCatalogs()) {
            // Empty is a valid result for an account with no visible databases.
            catalogs.next();
        }
    }

    @Override
    protected boolean resetConnection(Connection connection, JdbcConfig settings) throws SQLException {
        // Connector/J cannot switch back to an unspecified catalog with setCatalog(null).
        String catalog = connection.getCatalog();
        if (settings.database() == null && catalog != null && !catalog.isEmpty()) {
            return false;
        }
        if (settings.database() != null && !settings.database().equals(catalog)) {
            connection.setCatalog(settings.database());
        }
        connection.unwrap(JdbcConnection.class).resetServerState();
        return true;
    }
}
