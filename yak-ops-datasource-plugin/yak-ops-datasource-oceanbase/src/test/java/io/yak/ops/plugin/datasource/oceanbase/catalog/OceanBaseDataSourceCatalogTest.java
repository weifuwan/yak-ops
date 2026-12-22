package io.yak.ops.plugin.datasource.oceanbase.catalog;

import io.yak.ops.plugin.datasource.api.catalog.CatalogObjectType;
import io.yak.ops.plugin.datasource.api.catalog.CatalogPath;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalog;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalogColumn;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalogTable;
import io.yak.ops.plugin.datasource.oceanbase.param.OceanBaseConnectionParam;
import io.yak.ops.plugin.datasource.oceanbase.param.OceanBaseDataSourceProcessor;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OceanBaseDataSourceCatalogTest {

    private static final String DATABASE = "yak_ob_test";
    private static final String TABLE = "ob_cdc_test";
    private final DataSourceCatalog catalog = new OceanBaseDataSourceCatalog(DATABASE);

    @Test
    void selectsCatalogPerTenantWithoutChangingOracleBehavior() {
        OceanBaseDataSourceProcessor processor = new OceanBaseDataSourceProcessor();
        OceanBaseConnectionParam params = new OceanBaseConnectionParam();
        params.setDatabase(DATABASE);
        params.setCompatibleMode("MySQL");
        DataSourceCatalog mysql = processor.getCatalog(params);
        Assertions.assertTrue(mysql.supportsTablePaging());
        params.setCompatibleMode("oracle");
        Assertions.assertNull(processor.getCatalog(params));
        params.setCompatibleMode(null);
        Assertions.assertNull(processor.getCatalog(params));
    }

    @Test
    void mapsTypesAndPrimaryKeysForExactTableOnly() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet keys = mock(ResultSet.class);
        when(connection.prepareStatement(contains("INDEX_NAME = 'PRIMARY'"))).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(keys);
        when(keys.next()).thenReturn(true, false);
        when(keys.getString("TABLE_NAME")).thenReturn(TABLE);
        when(keys.getString("COLUMN_NAME")).thenReturn("id");

        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        ResultSet rows = mock(ResultSet.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getColumns(DATABASE, null, TABLE, "%")).thenReturn(rows);
        when(rows.next()).thenReturn(true, true, true, false);
        when(rows.getString("TABLE_NAME")).thenReturn("obXcdcXtest", TABLE, TABLE);
        when(rows.getString("COLUMN_NAME")).thenReturn("id", "salary");
        when(rows.getString("TYPE_NAME")).thenReturn("BIGINT", "DECIMAL");
        when(rows.getInt("DATA_TYPE")).thenReturn(Types.BIGINT, Types.DECIMAL);
        when(rows.getInt("COLUMN_SIZE")).thenReturn(19, 12);
        when(rows.getInt("DECIMAL_DIGITS")).thenReturn(0, 2);
        when(rows.getInt("NULLABLE")).thenReturn(DatabaseMetaData.columnNoNulls, DatabaseMetaData.columnNullable);
        when(rows.getInt("ORDINAL_POSITION")).thenReturn(1, 6);

        CatalogPath path = new CatalogPath(null, DATABASE, null, TABLE, CatalogObjectType.TABLE);
        List<DataSourceCatalogColumn> columns = catalog.listColumns(connection, path);
        Assertions.assertEquals(2, columns.size());
        Assertions.assertEquals("id", columns.get(0).getName());
        Assertions.assertEquals("BIGINT", columns.get(0).getTypeName());
        Assertions.assertTrue(columns.get(0).isPrimaryKey());
        Assertions.assertFalse(columns.get(0).getNullable());
        Assertions.assertFalse(columns.get(1).isPrimaryKey());
        Assertions.assertEquals(Integer.valueOf(Types.DECIMAL), columns.get(1).getJdbcType());
        Assertions.assertEquals(Integer.valueOf(12), columns.get(1).getSize());
        Assertions.assertEquals(Integer.valueOf(2), columns.get(1).getScale());
        Assertions.assertEquals(Integer.valueOf(6), columns.get(1).getOrdinalPosition());
        verify(statement).setString(1, DATABASE);
        verify(statement).setString(2, TABLE);
        verify(keys).close();
        verify(statement).close();
        verify(rows).close();
    }

    @Test
    void fetchesOrderedCompositeKeysOncePerPageAndPreservesKeylessTables() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement page = mock(PreparedStatement.class);
        ResultSet tables = mock(ResultSet.class);
        when(connection.prepareStatement(contains("ORDER BY TABLE_NAME LIMIT ? OFFSET ?"))).thenReturn(page);
        when(page.executeQuery()).thenReturn(tables);
        when(tables.next()).thenReturn(true, true, false);
        when(tables.getString("TABLE_NAME")).thenReturn(TABLE, "ob_cdc_view");
        when(tables.getString("TABLE_TYPE")).thenReturn("BASE TABLE", "VIEW");

        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet keys = mock(ResultSet.class);
        when(connection.prepareStatement(contains("ORDER BY TABLE_NAME, SEQ_IN_INDEX"))).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(keys);
        when(keys.next()).thenReturn(true, true, false);
        when(keys.getString("TABLE_NAME")).thenReturn(TABLE);
        when(keys.getString("COLUMN_NAME")).thenReturn("tenant_id", "id");

        List<DataSourceCatalogTable> result = catalog.listTables(connection, DATABASE, "cdc", 20, 10);
        Assertions.assertEquals(Arrays.asList("tenant_id", "id"), result.get(0).getPrimaryKeys());
        Assertions.assertTrue(result.get(1).getPrimaryKeys().isEmpty());
        verify(page).setString(2, "cdc");
        verify(page).setInt(3, 10);
        verify(page).setInt(4, 20);
        verify(statement).setString(2, TABLE);
        verify(statement).setString(3, "ob_cdc_view");
        verify(statement).executeQuery();
    }

    @Test
    void doesNotQueryOtherDatabasesOrEmptySelections() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> catalog.listColumns(null, "other", TABLE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> catalog.countTables(null, "other", null));
        Assertions.assertTrue(catalog.getTables(null, DATABASE, Collections.emptyList()).isEmpty());
    }
}
