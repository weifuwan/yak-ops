package org.apache.flink.cdc.connectors.jdbc.source.catalog;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;

/** JDBC-standard metadata catalog used for generic drivers. */
public final class GenericJdbcSourceCatalog extends AbstractJdbcSourceCatalog {

    public GenericJdbcSourceCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        super(config, dialect);
    }
}
