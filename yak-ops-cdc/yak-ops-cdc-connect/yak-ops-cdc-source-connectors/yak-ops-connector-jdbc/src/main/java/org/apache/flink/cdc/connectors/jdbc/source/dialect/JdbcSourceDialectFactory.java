package org.apache.flink.cdc.connectors.jdbc.source.dialect;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.JdbcSourceCatalog;

import java.sql.DatabaseMetaData;
import java.sql.SQLException;

/** Service provider contract for a database-specific JDBC source dialect and catalog. */
public interface JdbcSourceDialectFactory {

    String identifier();

    boolean supports(DatabaseMetaData metadata) throws SQLException;

    JdbcSourceDialect createDialect(DatabaseMetaData metadata) throws SQLException;

    JdbcSourceCatalog createCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect);
}
