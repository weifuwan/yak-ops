package org.apache.flink.cdc.connectors.jdbc.source.catalog;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Metadata access contract for the source side of the bounded JDBC connector. */
public interface JdbcSourceCatalog {

    List<String> listNamespaces();

    List<String> listSchemas(String namespace);

    List<TableId> listTables(String namespace, String schemaName);

    Schema getTableSchema(TableId tableId);

    Schema getTableSchema(Connection connection, TableId tableId) throws SQLException;
}
