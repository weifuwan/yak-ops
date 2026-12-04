package org.apache.flink.cdc.connectors.jdbc.source.dialect.oracle;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.JdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.oracle.OracleJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialectFactory;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;

/** Discovers Oracle JDBC sources. */
public final class OracleJdbcSourceDialectFactory implements JdbcSourceDialectFactory {

    @Override
    public String identifier() {
        return "oracle";
    }

    @Override
    public boolean supports(DatabaseMetaData metadata) throws SQLException {
        String product = metadata.getDatabaseProductName();
        return product != null && product.toLowerCase(Locale.ROOT).contains("oracle");
    }

    @Override
    public JdbcSourceDialect createDialect(DatabaseMetaData metadata) {
        return new OracleJdbcSourceDialect();
    }

    @Override
    public JdbcSourceCatalog createCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        return new OracleJdbcSourceCatalog(config, dialect);
    }
}
