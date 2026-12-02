package io.yak.ops.tools.datasource;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;

import javax.sql.DataSource;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.baomidou.mybatisplus.annotation.DbType;

class SchemaDaoTest {

    private SchemaDao newSchemaDao(boolean hasTables) throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        ResultSet tables = mock(ResultSet.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getCatalog()).thenReturn("yak-ops");
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getTables(eq("yak-ops"), any(), eq("%"), any())).thenReturn(tables);
        when(tables.next()).thenReturn(hasTables, false);
        when(tables.getString("TABLE_NAME")).thenReturn("t_yak_ops_user");
        when(tables.getString("TABLE_TYPE")).thenReturn("TABLE");
        return new SchemaDao(dataSource, DbType.MYSQL);
    }

    @Test
    void existingTablesAreDetected() throws Exception {
        Assertions.assertTrue(newSchemaDao(true).hasExistingTables());
    }

    @Test
    void emptyDatabaseCanBeInitialized() throws Exception {
        Assertions.assertFalse(newSchemaDao(false).hasExistingTables());
    }

    @Test
    void existingTableNamesAreAvailableForPartialInitializationDiagnostics() throws Exception {
        Assertions.assertEquals(
                java.util.Collections.singletonList("t_yak_ops_user"),
                newSchemaDao(true).getExistingTables());
    }
}
