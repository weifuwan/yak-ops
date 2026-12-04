package org.apache.flink.cdc.connectors.jdbc.source.catalog.mysql;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.AbstractJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;

/** MySQL catalog: databases are exposed through JDBC catalogs, not a separate schema level. */
public final class MySqlJdbcSourceCatalog extends AbstractJdbcSourceCatalog {

    public MySqlJdbcSourceCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        super(config, dialect);
    }
}
