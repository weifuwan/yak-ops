package org.apache.flink.cdc.connectors.jdbc.source.catalog.oracle;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.catalog.AbstractJdbcSourceCatalog;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;

import java.util.Collections;
import java.util.List;

/** Oracle catalog: the service is selected by the JDBC URL and users are schema namespaces. */
public final class OracleJdbcSourceCatalog extends AbstractJdbcSourceCatalog {

    public OracleJdbcSourceCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        super(config, dialect);
    }

    @Override
    public List<String> listNamespaces() {
        // Oracle does not expose a separate JDBC catalog level.
        return Collections.emptyList();
    }

    @Override
    public List<String> listSchemas(String namespace) {
        // Schema selection is independent of a JDBC catalog in Oracle.
        return super.listSchemas(null);
    }
}
