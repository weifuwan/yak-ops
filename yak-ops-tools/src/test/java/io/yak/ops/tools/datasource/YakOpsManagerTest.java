package io.yak.ops.tools.datasource;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.dao.plugin.api.dialect.DatabaseDialect;

import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class YakOpsManagerTest {

    private SchemaDao schemaDao;

    private DatabaseDialect databaseDialect;

    private YakOpsManager manager;

    @BeforeEach
    void setUp() {
        schemaDao = mock(SchemaDao.class);
        databaseDialect = mock(DatabaseDialect.class);
        manager = new YakOpsManager(schemaDao, databaseDialect);
    }

    private void mockRequiredTables() {
        when(databaseDialect.tableExists("t_yak_ops_user")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_project")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_workflow_instance")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_task_instance")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_user_preference")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_data_sync_execution_report")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_data_sync_table_report")).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_data_sync_recovery_point")).thenReturn(true);
    }

    @Test
    void newDatabaseIsInitializedAndValidated() throws Exception {
        when(databaseDialect.tableExists("t_yak_ops_version")).thenReturn(false, true);
        when(schemaDao.getCurrentVersion()).thenReturn("2.0.0");
        mockRequiredTables();

        manager.initializeOrValidate();

        verify(schemaDao).initSchema();
        verify(schemaDao).validateQuartzSchema();
        verify(schemaDao).validateDataSyncSchema();
        verify(schemaDao).validateModelingSchema();
    }

    @Test
    void initializedDatabaseIsValidatedWithoutRunningDdl() throws Exception {
        when(databaseDialect.tableExists("t_yak_ops_version")).thenReturn(true);
        when(schemaDao.getCurrentVersion()).thenReturn("2.0.0");
        mockRequiredTables();

        manager.initializeOrValidate();

        verify(schemaDao, never()).initSchema();
        verify(schemaDao).validateQuartzSchema();
        verify(schemaDao).validateDataSyncSchema();
        verify(schemaDao).validateModelingSchema();
    }

    @Test
    void historicalDatabaseVersionIsRejected() {
        when(databaseDialect.tableExists("t_yak_ops_version")).thenReturn(true);
        when(schemaDao.getCurrentVersion()).thenReturn("3.4.3");

        IllegalStateException ex = Assertions.assertThrows(
                IllegalStateException.class, () -> manager.initializeOrValidate());

        Assertions.assertTrue(ex.getMessage().contains("2.0.0"));
        verify(schemaDao, never()).initSchema();
        verify(schemaDao, never()).validateModelingSchema();
    }

    @Test
    void missingVersionRowIsRejected() {
        when(databaseDialect.tableExists("t_yak_ops_version")).thenReturn(true);

        IllegalStateException ex = Assertions.assertThrows(
                IllegalStateException.class, () -> manager.initializeOrValidate());

        Assertions.assertTrue(ex.getMessage().contains("version row is missing"));
        verify(schemaDao, never()).initSchema();
    }

    @Test
    void partialSchemaIsNotOverwritten() {
        when(schemaDao.getExistingTables()).thenReturn(Collections.singletonList("t_yak_ops_user"));

        IllegalStateException ex = Assertions.assertThrows(
                IllegalStateException.class, () -> manager.initializeOrValidate());

        Assertions.assertTrue(ex.getMessage().contains("t_yak_ops_user"));
        verify(schemaDao, never()).initSchema();
    }

    @Test
    void legacySchemaIsNotReinitialized() {
        when(schemaDao.hasLegacySchemaTables()).thenReturn(true);

        IllegalStateException ex = Assertions.assertThrows(
                IllegalStateException.class, () -> manager.initializeOrValidate());

        Assertions.assertTrue(ex.getMessage().contains("Legacy DolphinScheduler"));
        verify(schemaDao, never()).initSchema();
    }

    @Test
    void mixedLegacyAndNewSchemaIsRejected() {
        when(schemaDao.hasLegacySchemaTables()).thenReturn(true);
        when(databaseDialect.tableExists("t_yak_ops_version")).thenReturn(true);

        Assertions.assertThrows(
                IllegalStateException.class, () -> manager.initializeOrValidate());

        verify(schemaDao, never()).initSchema();
    }

    @Test
    void missingBaselineTableIsRejected() {
        when(databaseDialect.tableExists("t_yak_ops_version")).thenReturn(true);
        when(schemaDao.getCurrentVersion()).thenReturn("2.0.0");
        when(databaseDialect.tableExists("t_yak_ops_user")).thenReturn(true);

        Assertions.assertThrows(
                IllegalStateException.class, () -> manager.initializeOrValidate());

        verify(schemaDao, never()).initSchema();
    }
}
