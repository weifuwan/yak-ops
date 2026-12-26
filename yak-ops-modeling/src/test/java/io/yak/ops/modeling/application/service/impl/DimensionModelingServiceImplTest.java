package io.yak.ops.modeling.application.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.yak.ops.dao.entity.BusinessProcessPO;
import io.yak.ops.dao.entity.BusinessTypePO;
import io.yak.ops.dao.entity.DataDomainPO;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.VersionManagementPO;
import io.yak.ops.dao.entity.enums.DimensionDataTypeEnum;
import io.yak.ops.dao.entity.enums.DimensionTableTypeEnum;
import io.yak.ops.dao.entity.enums.DwModelEnum;
import io.yak.ops.dao.entity.enums.DwTypeEnum;
import io.yak.ops.dao.repository.modeling.BusinessProcessDao;
import io.yak.ops.dao.repository.modeling.BusinessTypeDao;
import io.yak.ops.dao.repository.modeling.BusinessTypeRelatedDataDomainDao;
import io.yak.ops.dao.repository.modeling.CodeStandardDao;
import io.yak.ops.dao.repository.modeling.DataDomainDao;
import io.yak.ops.dao.repository.modeling.DataMartDao;
import io.yak.ops.dao.repository.modeling.DimensionTableDao;
import io.yak.ops.dao.repository.modeling.DimensionTableFieldDao;
import io.yak.ops.dao.repository.modeling.DimensionDorisPublishDao;
import io.yak.ops.dao.repository.modeling.FieldStandardDao;
import io.yak.ops.dao.repository.modeling.ModifierDao;
import io.yak.ops.dao.repository.modeling.SubjectDomainDao;
import io.yak.ops.dao.repository.modeling.UnitStandardDao;
import io.yak.ops.dao.repository.modeling.VersionManagementDao;
import io.yak.ops.modeling.api.dto.dimension.DimensionTableDTO;
import io.yak.ops.modeling.api.dto.dimension.DimensionTableFieldDTO;
import io.yak.ops.modeling.api.vo.dimension.DimensionTableVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionTableFieldVO;
import io.yak.ops.modeling.api.vo.dwlayer.DwLayerVO;
import io.yak.ops.modeling.application.service.DimensionTreeBuilder;
import io.yak.ops.modeling.application.service.DwLayerService;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DimensionModelingServiceImplTest {

    private static final String LAYER_ID = "warehouse-layer-id";

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private DimensionTableDao dimensionTableDao;

    @Mock
    private BusinessProcessDao businessProcessDao;

    @Mock
    private BusinessTypeDao businessTypeDao;

    @Mock
    private BusinessTypeRelatedDataDomainDao businessTypeRelatedDataDomainDao;

    @Mock
    private DataDomainDao dataDomainDao;

    @Mock
    private DataMartDao dataMartDao;
    
    @Mock
    private FieldStandardDao fieldStandardDao;

    @Mock
    private CodeStandardDao codeStandardDao;

    @Mock
    private UnitStandardDao unitStandardDao;

    @Mock
    private SubjectDomainDao subjectDomainDao;

    @Mock
    private ModifierDao modifierDao;

    @Mock
    private DimensionTableFieldDao dimensionTableFieldDao;

    @Mock
    private DimensionDorisPublishDao dimensionDorisPublishDao;

    @Mock
    private VersionManagementDao versionManagementDao;

    @Mock
    private DwLayerService dwLayerService;

    @Mock
    private DimensionTreeBuilder dimensionTreeBuilder;

    @Mock
    private io.yak.ops.dao.repository.modeling.DerivativeIndicatorDao derivativeIndicatorDao;

    @Mock
    private io.yak.ops.dao.repository.modeling.ComposeIndicatorDao composeIndicatorDao;

    @InjectMocks
    private DimensionModelingServiceImpl service;

    @Test
    void shouldPersistSubmittedIndicatorVersion() {
        DimensionTablePO table = new DimensionTablePO();
        table.setTableType(DimensionTableTypeEnum.SUMMARY);
        when(dimensionTableDao.queryById("table-id")).thenReturn(table);
        io.yak.ops.dao.entity.DerivativeIndicatorPO indicator = new io.yak.ops.dao.entity.DerivativeIndicatorPO();
        indicator.setSubmit(true);
        when(derivativeIndicatorDao.queryById("indicator-id")).thenReturn(indicator);
        VersionManagementPO version = new VersionManagementPO();
        version.setVersionNumber(2);
        when(versionManagementDao.queryOne(any())).thenReturn(version);
        DimensionTableFieldDTO field = indicatorField();
        field.setOrdinal(0);
        DimensionTableFieldVO result = service.createField("table-id", field, "alice");
        assertEquals("indicator-id", result.getIndicatorId());
        assertEquals("DERIVATIVE", result.getIndicatorType());
        assertEquals(2, result.getIndicatorVersion());
        verify(dimensionTableFieldDao).insert(any());
    }

    @Test
    void shouldRejectDraftIndicator() {
        DimensionTablePO table = new DimensionTablePO();
        table.setTableType(DimensionTableTypeEnum.APPLICATION);
        when(dimensionTableDao.queryById("table-id")).thenReturn(table);
        io.yak.ops.dao.entity.DerivativeIndicatorPO indicator = new io.yak.ops.dao.entity.DerivativeIndicatorPO();
        indicator.setSubmit(false);
        when(derivativeIndicatorDao.queryById("indicator-id")).thenReturn(indicator);
        assertThrows(IllegalArgumentException.class, () -> service.createField("table-id", indicatorField(), "alice"));
        verify(dimensionTableFieldDao, never()).insert(any());
    }

    @Test
    void shouldRejectIndicatorInDetailTable() {
        DimensionTablePO table = new DimensionTablePO();
        table.setTableType(DimensionTableTypeEnum.DETAIL);
        when(dimensionTableDao.queryById("table-id")).thenReturn(table);
        assertThrows(IllegalArgumentException.class, () -> service.createField("table-id", indicatorField(), "alice"));
        verify(dimensionTableFieldDao, never()).insert(any());
    }

    private DimensionTableFieldDTO indicatorField() {
        DimensionTableFieldDTO field = new DimensionTableFieldDTO();
        field.setFieldName("visit_cnt");
        field.setDataType(DimensionDataTypeEnum.BIGINT);
        field.setFieldType(io.yak.ops.dao.entity.enums.DimensionFieldTypeEnum.MEASUREMENT);
        field.setIndicatorId("indicator-id");
        field.setIndicatorType("DERIVATIVE");
        field.setIndicatorVersion(2);
        return field;
    }

    @Test
    void shouldRejectDimensionTableTypeNotSupportedByWarehouseLayer() {
        DwLayerVO layer = layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.SUMMARY);
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DETAIL);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.create(dto));

        assertEquals("当前数仓分层不支持所选维度模型类型", exception.getMessage());
        verify(dimensionTableDao, never()).insert(any());
    }

    @Test
    void shouldPersistBusinessDimensionShortNameInCombinedLayer() {
        DwLayerVO layer = layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DIMENSION_DIM);
        layer.setCnName("公共维度层");
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer);
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        when(dimensionTableDao.insert(any())).thenReturn(1);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DIM);
        dto.setDomainId("domain-a");
        DimensionTableVO result = service.create(dto);

        assertEquals("公共维度层", result.getDwhName());
        ArgumentCaptor<DimensionTablePO> created = ArgumentCaptor.forClass(DimensionTablePO.class);
        verify(dimensionTableDao).insert(created.capture());
        assertEquals("sample_dimension", created.getValue().getEnShortName());
        assertNull(created.getValue().getTableName());
    }

    @Test
    void shouldAllowDimensionTableInCombinedLayer() {
        DwLayerVO layer = layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DIMENSION_DIM);
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer);
        when(dimensionTableDao.insert(any())).thenReturn(1);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        DimensionTableVO result = service.create(dimensionDto(DimensionTableTypeEnum.DIMENSION));

        assertEquals(DimensionTableTypeEnum.DIMENSION, result.getTableType());
        verify(dimensionTableDao).insert(any());
    }

    @Test
    void shouldRejectNewDimensionInApplicationLayer() {
        when(dwLayerService.selectById(LAYER_ID))
                .thenReturn(layer(DwTypeEnum.APPLICATION_LAYER, DwModelEnum.DIMENSION_DIM));

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DIM);
        dto.setDomainId("domain-a");
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.create(dto));

        assertEquals("创建维度仅支持公共层数仓分层", exception.getMessage());
        verify(dimensionTableDao, never()).insert(any());
    }

    @Test
    void shouldPreserveHistoricalDimensionBindingInApplicationLayer() {
        when(dwLayerService.selectById(LAYER_ID))
                .thenReturn(layer(DwTypeEnum.APPLICATION_LAYER, DwModelEnum.DIMENSION_DIM));
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        DimensionTablePO existing = new DimensionTablePO();
        existing.setId("table-id");
        existing.setDwhId(LAYER_ID);
        existing.setTableType(DimensionTableTypeEnum.DIM);
        existing.setEnShortName("sample_dimension");
        existing.setCnName("历史业务维度");
        existing.setDomainId("domain-a");
        when(dimensionTableDao.queryById("table-id")).thenReturn(existing);
        when(dimensionTableDao.updateById(any())).thenReturn(true);
        when(dimensionTableDao.update(any(), any())).thenReturn(1);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DIM);
        dto.setId("table-id");
        dto.setDomainId("domain-a");
        DimensionTableVO result = service.updateById(dto);

        assertEquals(LAYER_ID, result.getDwhId());
        verify(dimensionTableDao).updateById(any());
    }

    @Test
    void shouldRejectCreateInNoneLayer() {
        DwLayerVO layer = layer(DwTypeEnum.NONE_LAYER, null);
        layer.setCnName("未分层");
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.create(dimensionDto(DimensionTableTypeEnum.SOURCE)));

        assertEquals("未分层仅用于历史数据管理，不能在未分层下新建模型或迁入未分层", exception.getMessage());
        verify(dimensionTableDao, never()).insert(any());
    }

    @Test
    void shouldAllowHistoricalUnlayeredRecordToRemainUnlayered() {
        DwLayerVO layer = layer(DwTypeEnum.NONE_LAYER, null);
        layer.setCnName("未分层");
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer);
        DimensionTablePO existing = new DimensionTablePO();
        existing.setId("table-id");
        existing.setDwhId(LAYER_ID);
        existing.setTableType(DimensionTableTypeEnum.SOURCE);
        existing.setTableName("ods_customer");
        existing.setCnName("客户源表");
        existing.setDirector("owner");
        when(dimensionTableDao.queryById("table-id")).thenReturn(existing);
        when(dimensionTableDao.updateById(any())).thenReturn(true);
        when(dimensionTableDao.update(any(), any())).thenReturn(1);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.SOURCE);
        dto.setId("table-id");
        DimensionTableVO result = service.updateById(dto);

        assertEquals("未分层", result.getDwhName());
        verify(dimensionTableDao).updateById(any());
    }

    @Test
    void shouldRejectFieldStandardReferencesOutsideCurrentProject() {
        DimensionTablePO table = new DimensionTablePO();
        table.setId("table-id");
        when(dimensionTableDao.queryById("table-id")).thenReturn(table);
        when(fieldStandardDao.queryById("missing-standard")).thenReturn(null);

        DimensionTableFieldDTO field = new DimensionTableFieldDTO();
        field.setFieldName("customer_id");
        field.setDataType(DimensionDataTypeEnum.BIGINT);
        field.setFieldStdId("missing-standard");

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.createField("table-id", field, "alice"));

        assertEquals("关联字段标准不存在或不属于当前项目", exception.getMessage());
        verify(dimensionTableFieldDao, never()).insert(any());
    }

    @Test
    void shouldRequireFieldsBeforeSubmittingLogicalTables() {
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DETAIL));
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        BusinessProcessPO process = new BusinessProcessPO();
        process.setDataDomainId("domain-a");
        when(businessProcessDao.queryById("process-id")).thenReturn(process);
        DimensionTablePO existing = new DimensionTablePO();
        existing.setId("table-id");
        existing.setDwhId(LAYER_ID);
        existing.setTableType(DimensionTableTypeEnum.DETAIL);
        existing.setTableName("dwd_order_detail");
        existing.setCnName("订单明细");
        existing.setDirector("owner");
        existing.setDomainId("domain-a");
        existing.setBusProcessId("process-id");
        when(dimensionTableDao.queryById("table-id")).thenReturn(existing);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.submit("table-id"));

        assertEquals("提交前至少需要配置一个字段", exception.getMessage());
        verify(dimensionTableDao, never()).updateById(any());
    }

    @Test
    void shouldAllowBusinessDimensionSubmissionWithoutPhysicalFields() {
        DwLayerVO layer = layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DIMENSION_DIM);
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer);
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        DimensionTablePO existing = new DimensionTablePO();
        existing.setId("dimension-id");
        existing.setDwhId(LAYER_ID);
        existing.setTableType(DimensionTableTypeEnum.DIM);
        existing.setEnShortName("customer");
        existing.setCnName("客户维度");
        existing.setDomainId("domain-a");
        existing.setSubmit(Boolean.FALSE);
        when(dimensionTableDao.queryById("dimension-id")).thenReturn(existing);
        when(dimensionTableDao.updateById(any())).thenReturn(true);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        when(versionManagementDao.insert(any())).thenReturn(1);
        DimensionTableVO result = service.submit("dimension-id");

        assertEquals("客户维度", result.getCnName());
        verify(dimensionTableDao).updateById(any());
    }

    @Test
    void shouldRejectBusinessProcessFromAnotherDomain() {
        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DETAIL));
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        BusinessProcessPO process = new BusinessProcessPO();
        process.setDataDomainId("domain-b");
        when(businessProcessDao.queryById("process-id")).thenReturn(process);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DETAIL);
        dto.setDomainId("domain-a");
        dto.setBusProcessId("process-id");

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.create(dto));

        assertEquals("业务过程不属于所选数据域", exception.getMessage());
        verify(dimensionTableDao, never()).insert(any());
    }

    @Test
    void shouldAllowAnyExistingDomainWhenSelectedBusinessTypeHasNoLinks() {
        when(dwLayerService.selectById(LAYER_ID))
                .thenReturn(layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DIMENSION_DIM));
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        when(businessTypeDao.queryById("business-type-id")).thenReturn(new BusinessTypePO());
        when(businessTypeRelatedDataDomainDao.queryCount(any())).thenReturn(0L);
        when(dimensionTableDao.insert(any())).thenReturn(1);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DIM);
        dto.setDomainId("domain-a");
        dto.setBusTypeId("business-type-id");

        DimensionTableVO saved = service.create(dto);
        assertEquals("domain-a", saved.getDomainId());
        verify(dimensionTableDao).insert(any());
    }

    @Test
    void shouldAcceptLinkedDomainWhenBusinessTypeHasAssociations() {
        when(dwLayerService.selectById(LAYER_ID))
                .thenReturn(layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DIMENSION_DIM));
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        when(businessTypeDao.queryById("business-type-id")).thenReturn(new BusinessTypePO());
        when(businessTypeRelatedDataDomainDao.queryCount(any())).thenReturn(2L, 1L);
        when(dimensionTableDao.insert(any())).thenReturn(1);
        when(versionManagementDao.queryOne(any())).thenReturn(null);

        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DIM);
        dto.setDomainId("domain-a");
        dto.setBusTypeId("business-type-id");

        DimensionTableVO saved = service.create(dto);
        assertEquals("domain-a", saved.getDomainId());
        verify(dimensionTableDao).insert(any());
    }

    @Test
    void shouldRejectDomainNotAssociatedWithSelectedBusinessType() {
        when(dataDomainDao.queryById("domain-a")).thenReturn(new DataDomainPO());
        when(businessTypeDao.queryById("business-type-id")).thenReturn(new BusinessTypePO());
        when(businessTypeRelatedDataDomainDao.queryCount(any())).thenReturn(2L, 0L);

        when(dwLayerService.selectById(LAYER_ID)).thenReturn(layer(DwTypeEnum.PUBLIC_LAYER, DwModelEnum.DIMENSION));
        DimensionTableDTO dto = dimensionDto(DimensionTableTypeEnum.DIMENSION);
        dto.setDomainId("domain-a");
        dto.setBusTypeId("business-type-id");

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.create(dto));

        assertEquals("所选数据域未关联到当前业务分类", exception.getMessage());
        verify(dimensionTableDao, never()).insert(any());
    }

    @Test
    void shouldRollbackLogicalSnapshotWithoutRestoringDorisPublishConfiguration() throws Exception {
        DimensionTablePO current = new DimensionTablePO();
        current.setId("table-id");
        current.setTableType(DimensionTableTypeEnum.DETAIL);
        current.setTableName("dwd_order_detail");
        current.setCnName("订单明细");
        when(dimensionTableDao.queryById("table-id")).thenReturn(current);
        when(dimensionTableDao.update(any(), any())).thenReturn(1);
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.emptyList());

        VersionManagementPO version = new VersionManagementPO();
        version.setVersionNumber(2);
        version.setVersionData("snapshot-json");
        when(versionManagementDao.queryOne(any())).thenReturn(version);

        JsonNode root = org.mockito.Mockito.mock(JsonNode.class);
        when(root.isObject()).thenReturn(true);
        when(root.has("table")).thenReturn(true);
        when(objectMapper.readTree("snapshot-json")).thenReturn(root);

        Class<?> snapshotType = Class.forName(
                DimensionModelingServiceImpl.class.getName() + "$DimensionTableVersionSnapshot");
        Constructor<?> constructor = snapshotType.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object snapshot = constructor.newInstance();

        DimensionTablePO snapshotTable = new DimensionTablePO();
        snapshotTable.setId("old-table-id");
        snapshotTable.setTableType(DimensionTableTypeEnum.DETAIL);
        snapshotTable.setTableName("dwd_order_detail");
        snapshotTable.setCnName("订单明细");
        setSnapshotValue(snapshotType, snapshot, "table", snapshotTable);
        setSnapshotValue(snapshotType, snapshot, "fields", Collections.emptyList());
        doReturn(snapshot).when(objectMapper).treeToValue(any(JsonNode.class), any(Class.class));

        service.rollbackToVersion("table-id", 2, "alice");

        verify(dimensionTableDao).update(any(), any());
        verify(dimensionDorisPublishDao, never()).deleteByWrapper(any());
    }

    @Test
    void shouldForcePrimaryFieldsToNotNullWhenSavingField() {
        DimensionTablePO table = new DimensionTablePO();
        table.setId("table-id");
        when(dimensionTableDao.queryById("table-id")).thenReturn(table);
        when(dimensionTableFieldDao.insert(any())).thenReturn(1);

        DimensionTableFieldDTO dto = new DimensionTableFieldDTO();
        dto.setFieldName("customer_id");
        dto.setDataType(DimensionDataTypeEnum.BIGINT);
        dto.setOrdinal(0);
        dto.setPrimaryFlag(Boolean.TRUE);
        dto.setNotNull(Boolean.FALSE);

        service.createField("table-id", dto, "alice");

        ArgumentCaptor<DimensionTableFieldPO> fieldCaptor =
                ArgumentCaptor.forClass(DimensionTableFieldPO.class);
        verify(dimensionTableFieldDao).insert(fieldCaptor.capture());
        assertEquals(Boolean.TRUE, fieldCaptor.getValue().getPrimaryFlag());
        assertEquals(Boolean.FALSE, fieldCaptor.getValue().getCanNull());
    }

    @Test
    void shouldMigrateLegacyVersionKeyFieldsIntoPrimaryFlagOnRollback() throws Exception {
        DimensionTablePO current = new DimensionTablePO();
        current.setId("table-id");
        current.setTableType(DimensionTableTypeEnum.DETAIL);
        current.setTableName("dwd_order_detail");
        when(dimensionTableDao.queryById("table-id")).thenReturn(current);
        when(dimensionTableDao.update(any(), any())).thenReturn(1);
        when(dimensionTableFieldDao.queryList(any())).thenReturn(Collections.emptyList());
        when(dimensionTableFieldDao.insert(any())).thenReturn(1);

        VersionManagementPO version = new VersionManagementPO();
        version.setVersionNumber(2);
        version.setVersionData("snapshot-json");
        when(versionManagementDao.queryOne(any())).thenReturn(version);

        JsonNode root = org.mockito.Mockito.mock(JsonNode.class);
        JsonNode legacyKeys = org.mockito.Mockito.mock(JsonNode.class);
        JsonNode legacyKey = org.mockito.Mockito.mock(JsonNode.class);
        JsonNode legacyFieldId = org.mockito.Mockito.mock(JsonNode.class);
        when(root.isObject()).thenReturn(true);
        when(root.has("table")).thenReturn(true);
        when(root.get("dorisKeyFields")).thenReturn(legacyKeys);
        when(legacyKeys.isArray()).thenReturn(true);
        when(legacyKeys.iterator()).thenReturn(Collections.singletonList(legacyKey).iterator());
        when(legacyKey.hasNonNull("fieldId")).thenReturn(true);
        when(legacyKey.get("fieldId")).thenReturn(legacyFieldId);
        when(legacyFieldId.asText()).thenReturn("field-id");
        when(objectMapper.readTree("snapshot-json")).thenReturn(root);

        Class<?> snapshotType = Class.forName(
                DimensionModelingServiceImpl.class.getName() + "$DimensionTableVersionSnapshot");
        Constructor<?> constructor = snapshotType.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object snapshot = constructor.newInstance();

        DimensionTablePO snapshotTable = new DimensionTablePO();
        snapshotTable.setId("old-table-id");
        snapshotTable.setTableType(DimensionTableTypeEnum.DETAIL);
        snapshotTable.setTableName("dwd_order_detail");
        setSnapshotValue(snapshotType, snapshot, "table", snapshotTable);

        DimensionTableFieldPO snapshotField = new DimensionTableFieldPO();
        snapshotField.setId("field-id");
        snapshotField.setTableId("table-id");
        snapshotField.setFieldName("customer_id");
        snapshotField.setPrimaryFlag(Boolean.FALSE);
        snapshotField.setCanNull(Boolean.TRUE);
        setSnapshotValue(snapshotType, snapshot, "fields", Collections.singletonList(snapshotField));
        doReturn(snapshot).when(objectMapper).treeToValue(any(JsonNode.class), any(Class.class));

        service.rollbackToVersion("table-id", 2, "alice");

        ArgumentCaptor<DimensionTableFieldPO> fieldCaptor =
                ArgumentCaptor.forClass(DimensionTableFieldPO.class);
        verify(dimensionTableFieldDao).insert(fieldCaptor.capture());
        assertEquals(Boolean.TRUE, fieldCaptor.getValue().getPrimaryFlag());
        assertEquals(Boolean.FALSE, fieldCaptor.getValue().getCanNull());
    }

    private void setSnapshotValue(Class<?> snapshotType, Object snapshot, String name, Object value)
            throws Exception {
        Field field = snapshotType.getDeclaredField(name);
        field.setAccessible(true);
        field.set(snapshot, value);
    }

    private DwLayerVO layer(DwTypeEnum layerType, DwModelEnum modelType) {
        DwLayerVO layer = new DwLayerVO();
        layer.setId(LAYER_ID);
        layer.setDwType(layerType);
        layer.setDwModelType(modelType);
        return layer;
    }

    private DimensionTableDTO dimensionDto(DimensionTableTypeEnum tableType) {
        DimensionTableDTO dto = new DimensionTableDTO();
        dto.setDwhId(LAYER_ID);
        dto.setTableType(tableType);
        dto.setTableName(tableType == DimensionTableTypeEnum.DIM ? null : "sample_" + tableType.name().toLowerCase());
        dto.setEnShortName(tableType == DimensionTableTypeEnum.DIM ? "sample_dimension" : null);
        dto.setCnName("示例" + tableType.getName());
        return dto;
    }
}
