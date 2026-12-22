package io.yak.ops.plugin.datasource.oceanbase.catalog;

import io.yak.ops.plugin.datasource.api.catalog.CatalogCapabilities;
import io.yak.ops.plugin.datasource.api.catalog.CatalogFeature;
import io.yak.ops.plugin.datasource.api.catalog.CatalogIndex;
import io.yak.ops.plugin.datasource.api.catalog.CatalogNamespace;
import io.yak.ops.plugin.datasource.api.catalog.CatalogObject;
import io.yak.ops.plugin.datasource.api.catalog.CatalogObjectQuery;
import io.yak.ops.plugin.datasource.api.catalog.CatalogObjectType;
import io.yak.ops.plugin.datasource.api.catalog.CatalogPage;
import io.yak.ops.plugin.datasource.api.catalog.CatalogPath;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalog;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalogColumn;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalogTable;
import io.yak.ops.plugin.datasource.api.catalog.NamespaceLevel;
import io.yak.ops.plugin.datasource.api.datasource.ConnectionProperty;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** OceanBase MySQL tenant metadata, restricted to the configured database. */
public final class OceanBaseDataSourceCatalog implements DataSourceCatalog {

    private static final String TABLES = " FROM information_schema.TABLES WHERE TABLE_SCHEMA = ?";
    private static final String INDEXES = " FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = ?";
    private final String database;

    public OceanBaseDataSourceCatalog(String database) {
        if (database == null || database.trim().isEmpty()) {
            throw new IllegalArgumentException("OceanBase metadata requires a configured database");
        }
        this.database = database;
    }

    @Override
    public List<ConnectionProperty> getConnectionProperties() {
        return Collections.emptyList();
    }

    @Override
    public CatalogCapabilities getCapabilities() {
        return new CatalogCapabilities(Collections.singletonList(NamespaceLevel.DATABASE),
                Arrays.asList(CatalogObjectType.TABLE, CatalogObjectType.VIEW),
                Arrays.asList(CatalogFeature.COLUMNS, CatalogFeature.PRIMARY_KEYS,
                        CatalogFeature.INDEXES, CatalogFeature.COMMENTS));
    }

    private void checkDatabase(String requested) {
        if (requested != null && !requested.isEmpty() && !database.equals(requested)) {
            throw new IllegalArgumentException("Database is outside the configured OceanBase datasource");
        }
    }

    @Override
    public List<CatalogNamespace> listNamespaces(Connection connection, CatalogPath parent, NamespaceLevel level) {
        if (level != NamespaceLevel.DATABASE) {
            throw new UnsupportedOperationException("OceanBase MySQL exposes only the database level");
        }
        CatalogPath path = new CatalogPath(null, database, null, null, null);
        return Collections.singletonList(new CatalogNamespace(database, level, path, true));
    }

    @Override
    public boolean supportsTablePaging() {
        return true;
    }

    @Override
    public int countTables(Connection connection, String requested, String keyword) {
        checkDatabase(requested);
        return count(connection, null, keyword);
    }

    @Override
    public List<DataSourceCatalogTable> listTables(
            Connection connection, String requested, String keyword, int offset, int limit) {
        checkDatabase(requested);
        return tables(connection, null, keyword, Collections.emptyList(), offset, limit);
    }

    @Override
    public List<DataSourceCatalogTable> getTables(Connection connection, String requested, List<String> names) {
        checkDatabase(requested);
        if (names == null || names.isEmpty()) {
            return Collections.emptyList();
        }
        return tables(connection, null, null, names, 0, names.size());
    }

    @Override
    public CatalogPage<CatalogObject> listObjects(Connection connection, CatalogObjectQuery query) {
        if (query.getPath() != null) {
            checkDatabase(query.getPath().getDatabase());
        }
        CatalogObjectType type = query.getObjectType();
        int total = count(connection, type, query.getKeyword());
        List<DataSourceCatalogTable> page = tables(connection, type, query.getKeyword(),
                Collections.emptyList(), query.getOffset(), query.getLimit());
        return new CatalogPage<>(objects(page), total);
    }

    @Override
    public CatalogObject getObject(Connection connection, CatalogPath path) {
        checkDatabase(path.getDatabase());
        List<DataSourceCatalogTable> matches = tables(connection, path.getObjectType(), null,
                Collections.singletonList(path.getObjectName()), 0, 1);
        return matches.isEmpty() ? null : objects(matches).get(0);
    }

    @Override
    public List<CatalogObject> searchObjects(Connection connection, String keyword, int limit) {
        return objects(tables(connection, null, keyword, Collections.emptyList(), 0, limit));
    }

    private List<CatalogObject> objects(List<DataSourceCatalogTable> tables) {
        List<CatalogObject> objects = new ArrayList<>();
        for (DataSourceCatalogTable table : tables) {
            CatalogObjectType type = CatalogObjectType.TABLE;
            if ("VIEW".equalsIgnoreCase(table.getType())) {
                type = CatalogObjectType.VIEW;
            }
            CatalogPath path = new CatalogPath(null, database, null, table.getName(), type);
            objects.add(new CatalogObject(table.getName(), type, table.getRemarks(), path, true, table.getPrimaryKeys()));
        }
        return objects;
    }

    private String filter(CatalogObjectType type, String keyword, List<String> params) {
        params.add(database);
        String sql = TABLES;
        if (type == null) {
            sql += " AND TABLE_TYPE IN ('BASE TABLE', 'VIEW')";
        } else if (type == CatalogObjectType.TABLE) {
            sql += " AND TABLE_TYPE = 'BASE TABLE'";
        } else if (type == CatalogObjectType.VIEW) {
            sql += " AND TABLE_TYPE = 'VIEW'";
        } else {
            throw new IllegalArgumentException("Unsupported OceanBase object type: " + type);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            sql += " AND INSTR(LOWER(TABLE_NAME), LOWER(?)) > 0";
            params.add(keyword.trim());
        }
        return sql;
    }

    private int count(Connection connection, CatalogObjectType type, String keyword) {
        List<String> params = new ArrayList<>();
        String sql = "SELECT COUNT(*)" + filter(type, keyword, params);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count OceanBase tables", e);
        }
    }

    private List<DataSourceCatalogTable> tables(Connection connection, CatalogObjectType type, String keyword,
                                                List<String> names, int offset, int limit) {
        List<String> params = new ArrayList<>();
        String sql = "SELECT TABLE_NAME, TABLE_TYPE, TABLE_COMMENT" + filter(type, keyword, params);
        if (!names.isEmpty()) {
            sql += tableNamesFilter(names);
            params.addAll(names);
        }
        sql += " ORDER BY TABLE_NAME LIMIT ? OFFSET ?";
        List<DataSourceCatalogTable> page = new ArrayList<>();
        List<String> selected = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            statement.setInt(params.size() + 1, limit);
            statement.setInt(params.size() + 2, offset);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    String name = rows.getString("TABLE_NAME");
                    selected.add(name);
                    page.add(new DataSourceCatalogTable(name, rows.getString("TABLE_TYPE"),
                            rows.getString("TABLE_COMMENT"), null));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list OceanBase tables", e);
        }

        // Fetch keys once per page, after pagination so composite keys never span pages.
        if (!selected.isEmpty()) {
            Map<String, List<String>> keys = primaryKeys(connection, selected);
            page.replaceAll(table -> new DataSourceCatalogTable(table.getName(), table.getType(),
                    table.getRemarks(), keys.get(table.getName())));
        }
        return page;
    }

    private static String tableNamesFilter(List<String> names) {
        return " AND TABLE_NAME IN (" + String.join(",", Collections.nCopies(names.size(), "?")) + ")";
    }

    private static void bind(PreparedStatement statement, List<String> values) throws SQLException {
        for (int i = 0; i < values.size(); i++) {
            statement.setString(i + 1, values.get(i));
        }
    }

    private Map<String, List<String>> primaryKeys(Connection connection, List<String> names) {
        String sql = "SELECT TABLE_NAME, COLUMN_NAME" + INDEXES + " AND INDEX_NAME = 'PRIMARY'"
                + tableNamesFilter(names) + " ORDER BY TABLE_NAME, SEQ_IN_INDEX";
        Map<String, List<String>> keys = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, database);
            for (int i = 0; i < names.size(); i++) {
                statement.setString(i + 2, names.get(i));
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    keys.computeIfAbsent(rows.getString("TABLE_NAME"), ignored -> new ArrayList<>())
                            .add(rows.getString("COLUMN_NAME"));
                }
            }
            return keys;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load OceanBase primary keys", e);
        }
    }

    @Override
    public List<DataSourceCatalogColumn> listColumns(Connection connection, String requested, String tableName) {
        checkDatabase(requested);
        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("An OceanBase table name is required");
        }
        Set<String> keys = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        keys.addAll(primaryKeys(connection, Collections.singletonList(tableName))
                .getOrDefault(tableName, Collections.emptyList()));
        List<DataSourceCatalogColumn> columns = new ArrayList<>();
        try (ResultSet rows = connection.getMetaData().getColumns(database, null, tableName, "%")) {
            while (rows.next()) {
                // JDBC treats '_' and '%' in table names as pattern characters.
                if (!tableName.equals(rows.getString("TABLE_NAME"))) {
                    continue;
                }
                String name = rows.getString("COLUMN_NAME");
                int nullable = rows.getInt("NULLABLE");
                columns.add(new DataSourceCatalogColumn(name, rows.getString("TYPE_NAME"), rows.getInt("DATA_TYPE"),
                        integer(rows, "COLUMN_SIZE"), integer(rows, "DECIMAL_DIGITS"),
                        nullable == DatabaseMetaData.columnNullableUnknown ? null : nullable == DatabaseMetaData.columnNullable,
                        rows.getInt("ORDINAL_POSITION"), keys.contains(name), rows.getString("REMARKS")));
            }
            return columns;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load OceanBase columns", e);
        }
    }

    private static Integer integer(ResultSet rows, String column) throws SQLException {
        int value = rows.getInt(column);
        return rows.wasNull() ? null : value;
    }

    @Override
    public List<CatalogIndex> listIndexes(Connection connection, CatalogPath path) {
        checkDatabase(path.getDatabase());
        String sql = "SELECT INDEX_NAME, NON_UNIQUE, COLUMN_NAME" + INDEXES
                + " AND TABLE_NAME = ? ORDER BY INDEX_NAME, SEQ_IN_INDEX";
        Map<String, List<String>> columns = new LinkedHashMap<>();
        Map<String, Boolean> unique = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, database);
            statement.setString(2, path.getObjectName());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    String name = rows.getString("INDEX_NAME");
                    columns.computeIfAbsent(name, ignored -> new ArrayList<>()).add(rows.getString("COLUMN_NAME"));
                    unique.put(name, rows.getInt("NON_UNIQUE") == 0);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load OceanBase indexes", e);
        }
        List<CatalogIndex> indexes = new ArrayList<>();
        columns.forEach((name, fields) ->
                indexes.add(new CatalogIndex(name, fields, unique.get(name), "PRIMARY".equalsIgnoreCase(name))));
        return indexes;
    }
}
