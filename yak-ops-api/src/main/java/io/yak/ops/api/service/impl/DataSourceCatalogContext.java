package io.yak.ops.api.service.impl;

import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.plugin.datasource.api.catalog.CatalogPath;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalog;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.spi.datasource.ConnectionParam;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.BiFunction;

/** Resolve the catalog and open connections from the same authorized datasource configuration. */
final class DataSourceCatalogContext {

    private final DataSourceProcessor processor;
    private final ConnectionParam connectionParam;
    final DataSourceCatalog catalog;

    DataSourceCatalogContext(DataSource source) {
        processor = DataSourceUtils.getDatasourceProcessor(source.getType());
        if (processor == null) {
            throw new IllegalArgumentException("No registered datasource processor for " + source.getType());
        }
        connectionParam = processor.createConnectionParams(source.getConnectionParams());
        catalog = processor.getCatalog(connectionParam);
    }

    Connection openConnection() throws SQLException, IOException {
        return processor.getConnection(connectionParam);
    }

    <T> T withConnection(CatalogPath path, BiFunction<DataSourceCatalog, Connection, T> operation) {
        if (catalog == null) {
            return null;
        }
        try (Connection connection = processor.getConnection(connectionParam, path)) {
            return operation.apply(catalog, connection);
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("Failed to discover datasource catalog metadata", e);
        }
    }
}
