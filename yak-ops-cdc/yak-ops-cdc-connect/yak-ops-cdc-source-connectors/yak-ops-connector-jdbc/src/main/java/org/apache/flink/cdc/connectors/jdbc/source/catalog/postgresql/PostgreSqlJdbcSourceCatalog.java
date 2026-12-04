package org.apache.flink.cdc.connectors.jdbc.source.catalog.postgresql;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.AbstractJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;

/** PostgreSQL catalog: the connected database is the catalog and schemas are namespaces within it. */
public final class PostgreSqlJdbcSourceCatalog extends AbstractJdbcSourceCatalog {

    public PostgreSqlJdbcSourceCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        super(config, dialect);
    }
}
