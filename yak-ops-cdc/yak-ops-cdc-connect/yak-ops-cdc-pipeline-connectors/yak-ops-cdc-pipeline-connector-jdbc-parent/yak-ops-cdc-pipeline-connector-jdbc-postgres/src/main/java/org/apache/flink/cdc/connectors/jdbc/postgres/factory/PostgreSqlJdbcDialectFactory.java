package org.apache.flink.cdc.connectors.jdbc.postgres.factory;

import org.apache.flink.cdc.common.utils.Preconditions;
import org.apache.flink.cdc.connectors.jdbc.catalog.JdbcCatalog;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialectFactory;
import org.apache.flink.cdc.connectors.jdbc.postgres.catalog.PostgreSqlCatalog;
import org.apache.flink.cdc.connectors.jdbc.postgres.dialect.PostgreSqlDialect;

/** Discovers the PostgreSQL JDBC dialect and its metadata catalog. */
public final class PostgreSqlJdbcDialectFactory implements JdbcDialectFactory<JdbcSinkConfig> {

    @Override
    public String identifier() {
        return "postgresql";
    }

    @Override
    public JdbcDialect createDialect(JdbcSinkConfig config) {
        Preconditions.checkArgument(
                "postgresql".equalsIgnoreCase(config.getDialect()),
                "The PostgreSQL JDBC sink cannot handle dialect %s",
                config.getDialect());
        return new PostgreSqlDialect();
    }

    @Override
    public JdbcCatalog createCatalog(JdbcSinkConfig config, JdbcDialect dialect) {
        return new PostgreSqlCatalog(dialect, config);
    }
}
