package io.yak.ops.modeling.application.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionDorisPublishPO;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.entity.enums.DimensionDataTypeEnum;
import io.yak.ops.dao.entity.enums.DimensionTableTypeEnum;
import io.yak.ops.dao.entity.enums.DorisDataModelEnum;
import io.yak.ops.dao.entity.enums.DorisPublishModeEnum;
import io.yak.ops.dao.entity.enums.DorisPublishStatusEnum;
import io.yak.ops.dao.repository.modeling.DimensionDorisPublishDao;
import io.yak.ops.dao.repository.modeling.DimensionTableDao;
import io.yak.ops.dao.repository.modeling.DimensionTableFieldDao;
import io.yak.ops.dao.repository.modeling.VersionManagementDao;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;
import io.yak.ops.modeling.api.vo.dimension.DimensionDorisPublishVO;
import io.yak.ops.modeling.ddl.api.DdlEngine;
import io.yak.ops.modeling.ddl.api.DdlSessionFactory;
import io.yak.ops.modeling.ddl.session.DdlConnectionInfo;
import io.yak.ops.modeling.ddl.session.DdlSession;
import io.yak.ops.modeling.ddl.model.DdlRequest;
import io.yak.ops.modeling.ddl.model.DdlFieldTypeOption;
import io.yak.ops.modeling.ddl.doris.model.DorisOptions;
import io.yak.ops.modeling.ddl.doris.model.DorisTableModel;

import io.yak.ops.modeling.ddl.doris.SchemaVerificationException;
import io.yak.ops.modeling.ddl.model.DdlPlan;
import io.yak.ops.spi.enums.DbType;
import java.sql.Connection;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalog;

@ExtendWith(MockitoExtension.class)
class DimensionDorisServiceImplTest {

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @Mock private DimensionTableDao dimensionTableDao;
    @Mock private DimensionTableFieldDao dimensionTableFieldDao;
    @Mock private DimensionDorisPublishDao dimensionDorisPublishDao;
    @Mock private VersionManagementDao versionManagementDao;
    @Mock private DdlEngine ddlEngine;
    @Mock private DdlSessionFactory sessionFactory;
    @Mock private DimensionDorisPublishRecordService publishRecordService;
    @Mock private Connection connection;
    @Mock private DataSourceCatalog catalog;

    @InjectMocks
    private DimensionDorisServiceImpl service;

    @Test
    void shouldDelegatePreviewToDdlEngine() throws Exception {
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(dimensionDorisPublishDao.queryLatestSuccessful(
                anyString(), any(), anyString(), anyString())).thenReturn(null);
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class)))
                .thenReturn(new DdlPlan("CREATE TABLE ddl", Collections.singletonList("CREATE TABLE ddl"),
                        false, Collections.singletonList("customer_id")));

        DimensionDorisPublishVO preview =
                service.preview("table-id", request(), dorisDatasource());

        assertEquals("warehouse", preview.getTargetDatabase());
        assertEquals("dwd_order_detail", preview.getTargetTable());
        assertEquals("CREATE TABLE ddl", preview.getDdlContent());
        com.fasterxml.jackson.databind.JsonNode response = objectMapper.valueToTree(preview);
        assertEquals("CREATE TABLE ddl", response.get("ddl_content").asText());
        assertNull(response.get("ddl"));
        assertEquals(64, preview.getDdlHash().length());
        assertFalse(Boolean.TRUE.equals(preview.getNoChanges()));
        verify(dimensionDorisPublishDao).queryLatestSuccessful(
                "table-id", 100, "warehouse", "dwd_order_detail");
        verify(dimensionDorisPublishDao, never()).insert(any());
    }

    @Test
    void shouldRejectPreviewForUnsubmittedModel() {
        DimensionTablePO draft = table();
        draft.setSubmit(Boolean.FALSE);
        when(dimensionTableDao.queryById("table-id")).thenReturn(draft);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.preview("table-id", request(), dorisDatasource()));

        assertTrue(error.getMessage().contains("请先提交维度模型"));
    }

    @Test
    void shouldRequireConfirmationForAutomaticallyPlannedRecreate() throws Exception {
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class))).thenReturn(new DdlPlan(
                "DROP TABLE IF EXISTS ...; CREATE TABLE ...",
                Arrays.asList("DROP TABLE IF EXISTS ...", "CREATE TABLE ..."),
                false,
                Collections.singletonList("customer_id"),
                true,
                Collections.<String>emptyList(),
                Collections.<String>emptyList(),
                true,
                false,
                "SHOW CREATE TABLE ...",
                null,
                io.yak.ops.modeling.ddl.model.DdlPublishMode.DROP_RECREATE));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.publish("table-id", request(), dorisDatasource(), "tester"));

        assertTrue(error.getMessage().contains("确认后发布"));
        verify(publishRecordService, never()).createRunning(
                eq("table-id"), any(DimensionDorisPublishPO.class), any());
    }

    @Test
    void shouldPersistPublishStateOutsideDdlExecution() throws Exception {
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(versionManagementDao.queryList(any())).thenReturn(Collections.emptyList());
        when(dimensionDorisPublishDao.queryLatestSuccessful(
                anyString(), any(), anyString(), anyString())).thenReturn(null);
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class)))
                .thenReturn(new DdlPlan(
                        "CREATE TABLE ddl", Collections.singletonList("CREATE TABLE ddl"),
                        false, Collections.singletonList("customer_id")));
        when(publishRecordService.createRunning(
                eq("table-id"), any(DimensionDorisPublishPO.class), any()))
                .thenAnswer(invocation -> {
                    DimensionDorisPublishPO record = (DimensionDorisPublishPO) invocation.getArguments()[1];
                    record.setStatus(DorisPublishStatusEnum.RUNNING);
                    record.setStartedAt((java.util.Date) invocation.getArguments()[2]);
                    return record;
                });
        when(dimensionDorisPublishDao.queryById(anyString())).thenReturn(null);
        when(ddlEngine.execute(
                any(DdlSession.class), any(DdlRequest.class), any(DdlPlan.class), anyString()))
                .thenReturn("CREATE TABLE `warehouse`.`dwd_order_detail` (...)");

        DimensionDorisPublishVO published =
                service.publish("table-id", request(), dorisDatasource(), "tester");

        assertEquals(DorisPublishStatusEnum.SUCCESS, published.getStatus());
        assertEquals(DorisDataModelEnum.DUPLICATE, published.getTableModel());
        assertEquals(DorisPublishModeEnum.INCREMENTAL, published.getPublishMode());
        verify(publishRecordService).createRunning(
                eq("table-id"), any(DimensionDorisPublishPO.class), any());
        verify(publishRecordService).updatePhysicalSchema(
                anyString(), eq("CREATE TABLE `warehouse`.`dwd_order_detail` (...)"), eq("tester"));
        verify(publishRecordService).updateStatus(
                anyString(), eq(DorisPublishStatusEnum.SUCCESS), eq(null), any(), any(), any(), eq("tester"));
        verify(ddlEngine).execute(
                any(DdlSession.class), any(DdlRequest.class), any(DdlPlan.class), anyString());
    }

    @Test
    void shouldPersistVerificationFailureSeparatelyAndKeepObservedPhysicalSchema() throws Exception {
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(versionManagementDao.queryList(any())).thenReturn(Collections.emptyList());
        when(dimensionDorisPublishDao.queryLatestSuccessful(
                anyString(), any(), anyString(), anyString())).thenReturn(null);
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class)))
                .thenReturn(new DdlPlan(
                        "CREATE TABLE ddl", Collections.singletonList("CREATE TABLE ddl"),
                        false, Collections.singletonList("customer_id")));
        when(publishRecordService.createRunning(
                eq("table-id"), any(DimensionDorisPublishPO.class), any()))
                .thenAnswer(invocation -> {
                    DimensionDorisPublishPO record = (DimensionDorisPublishPO) invocation.getArguments()[1];
                    record.setStatus(DorisPublishStatusEnum.RUNNING);
                    record.setStartedAt((java.util.Date) invocation.getArguments()[2]);
                    return record;
                });
        when(dimensionDorisPublishDao.queryById(anyString())).thenReturn(null);
        when(ddlEngine.execute(
                any(DdlSession.class), any(DdlRequest.class), any(DdlPlan.class), anyString()))
                .thenThrow(new SchemaVerificationException(
                        "Doris DDL 已执行，但物理结构校验未通过：字段类型不一致",
                        "CREATE TABLE warehouse.dwd_order_detail (...)"));

        DimensionDorisPublishVO published =
                service.publish("table-id", request(), dorisDatasource(), "tester");

        assertEquals(DorisPublishStatusEnum.VERIFY_FAILED, published.getStatus());
        assertEquals("CREATE TABLE warehouse.dwd_order_detail (...)", published.getPhysicalSchema());
        verify(publishRecordService).updatePhysicalSchema(
                anyString(),
                eq("CREATE TABLE warehouse.dwd_order_detail (...)"),
                eq("tester"));
        verify(publishRecordService).updateStatus(
                anyString(),
                eq(DorisPublishStatusEnum.VERIFY_FAILED),
                anyString(),
                any(),
                any(),
                any(),
                eq("tester"));
    }

    @Test
    void shouldAlwaysLoadHistoricalBaselineForAutomaticPreview() throws Exception {
        DimensionDorisPublishDTO dto = request();
        dto.setPublishMode(DorisPublishModeEnum.DROP_RECREATE);
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(dimensionDorisPublishDao.queryLatestSuccessful(
                anyString(), any(), anyString(), anyString())).thenReturn(null);
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class)))
                .thenAnswer(invocation -> {
                    DdlRequest ddlRequest = (DdlRequest) invocation.getArguments()[1];
                    DorisOptions options = ddlRequest.getOptions(DorisOptions.class);
                    assertEquals(io.yak.ops.modeling.ddl.model.DdlPublishMode.INCREMENTAL,
                            ddlRequest.getPublishMode());
                    assertNull(options.getPreviousTableModel());
                    assertTrue(options.getPreviousKeyFields().isEmpty());
                    assertNull(options.getPreviousPhysicalSchema());
                    return new DdlPlan(
                            "CREATE TABLE ...",
                            Collections.singletonList("CREATE TABLE ..."),
                            false,
                            Collections.singletonList("customer_id"));
                });

        service.preview("table-id", dto, dorisDatasource());

        verify(dimensionDorisPublishDao).queryLatestSuccessful(
                "table-id", 100, "warehouse", "dwd_order_detail");
    }

    @Test
    void shouldRequireExplicitConfirmationBeforeDroppingPhysicalColumns() throws Exception {
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(versionManagementDao.queryList(any())).thenReturn(Collections.emptyList());
        when(dimensionDorisPublishDao.queryLatestSuccessful(
                anyString(), any(), anyString(), anyString())).thenReturn(null);
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class)))
                .thenReturn(new DdlPlan(
                        "ALTER TABLE ... DROP COLUMN `legacy_note`",
                        Collections.singletonList("ALTER TABLE ... DROP COLUMN `legacy_note`"),
                        false,
                        Collections.singletonList("customer_id"),
                        true,
                        Collections.<String>emptyList(),
                        Collections.singletonList("legacy_note"),
                        true,
                        false,
                        "SHOW CREATE TABLE ...",
                        null));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.publish("table-id", request(), dorisDatasource(), "tester"));

        assertTrue(error.getMessage().contains("确认后发布"));
        verify(publishRecordService, never()).createRunning(
                eq("table-id"), any(DimensionDorisPublishPO.class), any());
    }

    @Test
    void shouldRejectStaleDdlHashForDestructiveColumnConfirmation() throws Exception {
        DimensionDorisPublishDTO dto = request();
        dto.setConfirmDropColumns(Boolean.TRUE);
        dto.setConfirmedDdlHash("stale-preview-hash");
        when(dimensionTableDao.queryById("table-id")).thenReturn(table());
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.singletonList(
                field("customer_id", DimensionDataTypeEnum.BIGINT)));
        when(versionManagementDao.queryList(any())).thenReturn(Collections.emptyList());
        when(dimensionDorisPublishDao.queryLatestSuccessful(
                anyString(), any(), anyString(), anyString())).thenReturn(null);
        when(sessionFactory.open(any(DdlConnectionInfo.class)))
                .thenReturn(new DdlSession("DORIS", connection, catalog, "warehouse"));
        when(ddlEngine.plan(any(DdlSession.class), any(DdlRequest.class)))
                .thenReturn(new DdlPlan(
                        "ALTER TABLE ... DROP COLUMN `legacy_note`",
                        Collections.singletonList("ALTER TABLE ... DROP COLUMN `legacy_note`"),
                        false,
                        Collections.singletonList("customer_id"),
                        true,
                        Collections.<String>emptyList(),
                        Collections.singletonList("legacy_note"),
                        true,
                        false,
                        "SHOW CREATE TABLE ...",
                        null));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.publish("table-id", dto, dorisDatasource(), "tester"));

        assertTrue(error.getMessage().contains("物理结构已变化"));
        verify(publishRecordService, never()).createRunning(
                eq("table-id"), any(DimensionDorisPublishPO.class), any());
    }

    @Test
    void shouldExposeDorisFieldTypeOptions() {
        when(ddlEngine.getFieldTypeOptions("DORIS")).thenReturn(Arrays.asList(
                new io.yak.ops.modeling.ddl.model.DdlFieldTypeOption(
                        "DECIMAL", "DECIMAL", "DECIMAL", null, 38, 38)));

        assertEquals("DECIMAL", service.getFieldTypeOptions().get(0).getCode());
        assertEquals("DECIMAL", service.getFieldTypeOptions().get(0).getParameterType());
    }

    private DimensionTablePO table() {
        DimensionTablePO table = new DimensionTablePO();
        table.setId("table-id");
        table.setTableType(DimensionTableTypeEnum.DETAIL);
        table.setTableName("dwd_order_detail");
        table.setCnName("订单明细");
        table.setSubmit(Boolean.TRUE);
        return table;
    }

    private DimensionTableFieldPO field(String name, DimensionDataTypeEnum type) {
        DimensionTableFieldPO field = new DimensionTableFieldPO();
        field.setId("field-" + name);
        field.setTableId("table-id");
        field.setOrdinal(0);
        field.setFieldName(name);
        field.setCnName(name);
        field.setDataType(type);
        field.setCanNull(Boolean.TRUE);
        return field;
    }

    private DimensionDorisPublishDTO request() {
        DimensionDorisPublishDTO dto = new DimensionDorisPublishDTO();
        dto.setDatasourceId(100);
        dto.setTableModel(DorisDataModelEnum.DUPLICATE);
        dto.setPublishMode(DorisPublishModeEnum.INCREMENTAL);
        dto.setPublishRemark("测试发布");
        return dto;
    }

    private DataSource dorisDatasource() {
        DataSource datasource = new DataSource();
        datasource.setId(100);
        datasource.setName("test-doris");
        datasource.setType(DbType.DORIS);
        datasource.setConnectionParams("{\"database\":\"warehouse\"}");
        return datasource;
    }
}
