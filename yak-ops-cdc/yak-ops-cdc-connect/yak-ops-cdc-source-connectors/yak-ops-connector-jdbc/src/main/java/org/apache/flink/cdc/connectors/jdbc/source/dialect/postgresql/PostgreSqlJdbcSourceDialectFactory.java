package org.apache.flink.cdc.connectors.jdbc.source.dialect.postgresql;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.JdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.postgresql.PostgreSqlJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialectFactory;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;

/** Discovers PostgreSQL JDBC sources. */
public final class PostgreSqlJdbcSourceDialectFactory implements JdbcSourceDialectFactory {

    @Override
    public String identifier() {
        return "postgresql";
    }

    @Override
    public boolean supports(DatabaseMetaData metadata) throws SQLException {
        String product = metadata.getDatabaseProductName();
        return product != null && product.toLowerCase(Locale.ROOT).contains("postgresql");
    }

    @Override
    public JdbcSourceDialect createDialect(DatabaseMetaData metadata) {
        return new PostgreSqlJdbcSourceDialect();
    }

    @Override
    public JdbcSourceCatalog createCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        return new PostgreSqlJdbcSourceCatalog(config, dialect);
    }
}
