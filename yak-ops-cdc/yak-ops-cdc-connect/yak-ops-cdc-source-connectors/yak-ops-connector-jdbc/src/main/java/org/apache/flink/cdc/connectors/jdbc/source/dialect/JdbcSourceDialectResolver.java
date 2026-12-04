package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.JdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.connection.JdbcSourceConnectionFactory;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/** Resolves vendor providers first and falls back to the generic JDBC implementation. */
public final class JdbcSourceDialectResolver {

    private JdbcSourceDialectResolver() {}

    public static JdbcSourceDialectFactory resolveFactory(DatabaseMetaData metadata)
            throws SQLException {
        List<JdbcSourceDialectFactory> factories = loadFactories();
        for (JdbcSourceDialectFactory factory : factories) {
            if (!"generic".equalsIgnoreCase(factory.identifier()) && factory.supports(metadata)) {
                return factory;
            }
        }
        for (JdbcSourceDialectFactory factory : factories) {
            if ("generic".equalsIgnoreCase(factory.identifier())) {
                return factory;
            }
        }
        return new GenericJdbcSourceDialectFactory();
    }

    public static JdbcSourceDialect resolve(DatabaseMetaData metadata) throws SQLException {
        JdbcSourceDialectFactory factory = resolveFactory(metadata);
        return factory.createDialect(metadata);
    }

    public static JdbcSourceCatalog createCatalog(JdbcSourceConfig config) {
        try (Connection connection = JdbcSourceConnectionFactory.openConnection(config)) {
            JdbcSourceDialectFactory factory = resolveFactory(connection.getMetaData());
            JdbcSourceDialect dialect = factory.createDialect(connection.getMetaData());
            return factory.createCatalog(config, dialect);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize JDBC source catalog", e);
        }
    }

    private static List<JdbcSourceDialectFactory> loadFactories() {
        Map<String, JdbcSourceDialectFactory> discovered = new LinkedHashMap<>();
        ClassLoader connectorLoader = JdbcSourceDialectResolver.class.getClassLoader();
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        loadFactories(connectorLoader, discovered);
        if (contextLoader != null && contextLoader != connectorLoader) {
            loadFactories(contextLoader, discovered);
        }
        return new ArrayList<>(discovered.values());
    }

    private static void loadFactories(
            ClassLoader loader, Map<String, JdbcSourceDialectFactory> discovered) {
        if (loader == null) {
            return;
        }
        try {
            ServiceLoader.load(JdbcSourceDialectFactory.class, loader)
                    .forEach(factory -> discovered.putIfAbsent(factory.getClass().getName(), factory));
        } catch (ServiceConfigurationError e) {
            throw new IllegalStateException("Failed to load JDBC source dialect providers", e);
        }
    }
}
