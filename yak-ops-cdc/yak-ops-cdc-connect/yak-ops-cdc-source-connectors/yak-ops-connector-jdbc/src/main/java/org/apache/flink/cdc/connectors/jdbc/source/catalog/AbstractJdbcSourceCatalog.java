package org.apache.flink.cdc.connectors.jdbc.source.catalog;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.source.connection.JdbcSourceConnectionFactory;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.JdbcSourceDialect;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

/** Shared JDBC metadata implementation; vendor catalogs override only real metadata differences. */
public abstract class AbstractJdbcSourceCatalog implements JdbcSourceCatalog {

    protected final JdbcSourceConfig config;
    protected final JdbcSourceDialect dialect;

    protected AbstractJdbcSourceCatalog(JdbcSourceConfig config, JdbcSourceDialect dialect) {
        this.config = config;
        this.dialect = dialect;
    }

    @Override
    public List<String> listNamespaces() {
        if (dialect.isCatalogBased()) {
            return Collections.emptyList();
        }
        try (Connection connection = JdbcSourceConnectionFactory.openConnection(config)) {
            List<String> values = new ArrayList<>();
            try (ResultSet resultSet = connection.getMetaData().getCatalogs()) {
                while (resultSet.next()) {
                    values.add(resultSet.getString("TABLE_CAT"));
                }
            }
            return values;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list JDBC namespaces", e);
        }
    }

    @Override
    public List<String> listSchemas(String namespace) {
        try (Connection connection = JdbcSourceConnectionFactory.openConnection(config)) {
            DatabaseMetaData metadata = connection.getMetaData();
            List<String> values = new ArrayList<>();
            if (dialect.isCatalogBased()) {
                try (ResultSet resultSet = metadata.getCatalogs()) {
                    while (resultSet.next()) {
                        values.add(resultSet.getString("TABLE_CAT"));
                    }
                }
            } else {
                try (ResultSet resultSet = metadata.getSchemas(namespace, null)) {
                    while (resultSet.next()) {
                        values.add(resultSet.getString("TABLE_SCHEM"));
                    }
                }
            }
            return values;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list JDBC schemas", e);
        }
    }

    @Override
    public List<TableId> listTables(String namespace, String schemaName) {
        try (Connection connection = JdbcSourceConnectionFactory.openConnection(config)) {
            DatabaseMetaData metadata = connection.getMetaData();
            String catalog = dialect.catalogForLookup(namespace, schemaName);
            String schema = dialect.schemaForLookup(namespace, schemaName);
            List<TableId> values = new ArrayList<>();
            try (ResultSet resultSet =
                    metadata.getTables(catalog, schema, "%", new String[] {"TABLE"})) {
                while (resultSet.next()) {
                    values.add(
                            dialect.toTableId(
                                    resultSet.getString("TABLE_CAT"),
                                    resultSet.getString("TABLE_SCHEM"),
                                    resultSet.getString("TABLE_NAME")));
                }
            }
            return values;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list JDBC tables", e);
        }
    }

    @Override
    public Schema getTableSchema(TableId tableId) {
        try (Connection connection = JdbcSourceConnectionFactory.openConnection(config)) {
            return getTableSchema(connection, tableId);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read JDBC table schema: " + tableId, e);
        }
    }

    @Override
    public Schema getTableSchema(Connection connection, TableId tableId) throws SQLException {
        DatabaseMetaData metadata = connection.getMetaData();
        String catalog = dialect.catalogForLookup(tableId.getNamespace(), tableId.getSchemaName());
        String schema = dialect.schemaForLookup(tableId.getNamespace(), tableId.getSchemaName());
        String tablePattern = escapePattern(metadata, tableId.getTableName());

        List<Column> columns = new ArrayList<>();
        try (ResultSet resultSet = metadata.getColumns(catalog, schema, tablePattern, "%")) {
            while (resultSet.next()) {
                String name = resultSet.getString("COLUMN_NAME");
                DataType dataType =
                        dialect.toDataType(
                                resultSet.getInt("DATA_TYPE"),
                                resultSet.getString("TYPE_NAME"),
                                resultSet.getInt("COLUMN_SIZE"),
                                resultSet.getInt("DECIMAL_DIGITS"));
                if (resultSet.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls) {
                    dataType = dataType.notNull();
                }
                columns.add(Column.physicalColumn(name, dataType, resultSet.getString("REMARKS")));
            }
        }
        if (columns.isEmpty()) {
            throw new SQLException("Table does not exist or has no visible columns: " + tableId);
        }

        TreeMap<Short, String> primaryKeys = new TreeMap<>();
        try (ResultSet resultSet =
                metadata.getPrimaryKeys(catalog, schema, tableId.getTableName())) {
            while (resultSet.next()) {
                primaryKeys.put(
                        resultSet.getShort("KEY_SEQ"), resultSet.getString("COLUMN_NAME"));
            }
        }
        return Schema.newBuilder()
                .setColumns(columns)
                .primaryKey(new ArrayList<>(primaryKeys.values()))
                .build();
    }

    private static String escapePattern(DatabaseMetaData metadata, String value)
            throws SQLException {
        String escape = metadata.getSearchStringEscape();
        if (escape == null || escape.isEmpty()) {
            return value;
        }
        return value.replace(escape, escape + escape)
                .replace("_", escape + "_")
                .replace("%", escape + "%");
    }
}
