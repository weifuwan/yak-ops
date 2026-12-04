package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.GenericJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.JdbcSourceCatalog;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;

/** Default provider used when no database-specific JDBC source dialect matches. */
public final class GenericJdbcSourceDialectFactory implements JdbcSourceDialectFactory {

    @Override
    public String identifier() {
        return "generic";
    }

    @Override
    public boolean supports(DatabaseMetaData metadata) {
        return true;
    }

    @Override
    public JdbcSourceDialect createDialect(DatabaseMetaData metadata) throws SQLException {
        return new GenericJdbcSourceDialect(metadata);
    }

    @Override
    public JdbcSourceCatalog createCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        return new GenericJdbcSourceCatalog(config, dialect);
    }
}
