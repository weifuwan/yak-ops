package org.apache.flink.cdc.connectors.jdbc.source.dialect.mysql;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.JdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.mysql.MySqlJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialectFactory;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;

/** Discovers MySQL-compatible JDBC sources. */
public final class MySqlJdbcSourceDialectFactory implements JdbcSourceDialectFactory {

    @Override
    public String identifier() {
        return "mysql";
    }

    @Override
    public boolean supports(DatabaseMetaData metadata) throws SQLException {
        String product = metadata.getDatabaseProductName();
        if (product == null) {
            return false;
        }
        String normalized = product.toLowerCase(Locale.ROOT);
        return normalized.contains("mysql") || normalized.contains("mariadb");
    }

    @Override
    public JdbcSourceDialect createDialect(DatabaseMetaData metadata) {
        return new MySqlJdbcSourceDialect();
    }

    @Override
    public JdbcSourceCatalog createCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        return new MySqlJdbcSourceCatalog(config, dialect);
    }
}
