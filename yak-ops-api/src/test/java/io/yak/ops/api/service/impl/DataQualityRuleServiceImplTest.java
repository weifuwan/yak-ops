package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchGenerateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityMonitorService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityThresholdLevel;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;
import io.yak.ops.spi.enums.DbType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataQualityRuleServiceImplTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityMetadataDao qualityMetadataDao;
    @Mock
    private DataSourceDao dataSourceDao;
    @Mock
    private QualityRuleDao qualityRuleDao;
    @Mock
    private QualityMonitorRuleDao qualityMonitorRuleDao;
    @Mock
    private QualityTagDao qualityTagDao;
    @Mock
    private QualityRuleTagDao qualityRuleTagDao;

    @Mock
    private DataQualityMonitorService monitorService;

    private DataQualityRuleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DataQualityRuleServiceImpl(projectService, qualityMetadataDao, dataSourceDao,
                qualityRuleDao, qualityMonitorRuleDao, qualityTagDao, qualityRuleTagDao,
                new DataQualityRuleSupport(), monitorService);
    }

    @Test
    void batchGenerateSkipsExistingTemplateRulesAndCreatesOthers() {
        DataQualityRuleBatchGenerateRequest request = validRequest(
                Arrays.asList("table-1", "table-2"));
        request.setNameSuffix("_日检");
        request.setSeverity(DataQualitySeverity.STRONG);
        request.setQualityDimension(DataQualityQualityDimension.TIMELINESS);
        request.setDescription("批量规则");
        PublishedQualityTableRow table1 = published("table-1", "dim_order", "owner-1");
        PublishedQualityTableRow table2 = published("table-2", "dim_user", "owner-2");
        when(qualityMetadataDao.queryPublishedTablesByIds(1001L, Arrays.asList("table-1", "table-2")))
                .thenReturn(Arrays.asList(table1, table2));
        when(dataSourceDao.queryById(10)).thenReturn(dataSource());
        QualityRulePO existing = new QualityRulePO();
        existing.setRuleName("dim_order_表行数-固定值");
        existing.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        when(qualityRuleDao.queryByDimensionTableId(1001L, "table-1"))
                .thenReturn(Collections.singletonList(existing));
        when(qualityRuleDao.queryByDimensionTableId(1001L, "table-2"))
                .thenReturn(Collections.emptyList());

        Map<String, Object> result = service.batchGenerateRules(user(), 1001L, request);

        assertEquals(1, ((Number) result.get("createdCount")).intValue());
        assertEquals(1, ((Number) result.get("skippedCount")).intValue());
        assertEquals(1, ((List<?>) result.get("created")).size());
        assertEquals(1, ((List<?>) result.get("skipped")).size());
        ArgumentCaptor<QualityRulePO> captor = ArgumentCaptor.forClass(QualityRulePO.class);
        verify(qualityRuleDao).insert(captor.capture());
        QualityRulePO inserted = captor.getValue();
        assertEquals("table-2", inserted.getDimensionTableId());
        assertEquals("dim_user_表行数-固定值_日检", inserted.getRuleName());
        assertEquals(DataQualitySeverity.STRONG, inserted.getSeverity());
        assertEquals(DataQualityQualityDimension.TIMELINESS, inserted.getQualityDimension());
        assertEquals("owner-2", inserted.getOwnerName());
        assertEquals("批量规则", inserted.getDescription());
        assertEquals(1001L, inserted.getProjectCode().longValue());
        assertEquals("tester", inserted.getCreatedBy());
        assertTrue(inserted.getEnabled());
    }

    @Test
    void batchGenerateRejectsColumnTemplateWithoutField() {
        DataQualityRuleBatchGenerateRequest request = validRequest(Collections.singletonList("table-1"));
        request.setTemplateCode("COLUMN_NULL_COUNT_FIXED");

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.batchGenerateRules(user(), 1001L, request));
        assertTrue(exception.getMessage().contains("字段级模板需要为每张表选择字段"));
        verify(qualityMetadataDao, never()).queryPublishedTablesByIds(anyLong(), anyList());
        verify(qualityRuleDao, never()).insert(any(QualityRulePO.class));
    }

    @Test
    void batchGenerateRejectsWholeBatchAndReturnsAllModelErrors() {
        DataQualityRuleBatchGenerateRequest request = validRequest(
                Arrays.asList("table-1", "table-2", "table-missing"));
        PublishedQualityTableRow table1 = published("table-1", "dim_order", "owner-1");
        PublishedQualityTableRow table2 = published("table-2", "dim_user", "owner-2");
        when(qualityMetadataDao.queryPublishedTablesByIds(anyLong(), anyList()))
                .thenReturn(Arrays.asList(table1, table2));
        when(dataSourceDao.queryById(10)).thenReturn(dataSource());
        when(qualityRuleDao.queryByDimensionTableId(1001L, "table-1"))
                .thenReturn(Collections.emptyList());
        QualityRulePO conflicting = new QualityRulePO();
        conflicting.setRuleName("dim_user_表行数-固定值");
        conflicting.setTemplateCode("CUSTOM_SQL");
        when(qualityRuleDao.queryByDimensionTableId(1001L, "table-2"))
                .thenReturn(Collections.singletonList(conflicting));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.batchGenerateRules(user(), 1001L, request));
        assertTrue(exception.getMessage().contains("table-missing"));
        assertTrue(exception.getMessage().contains("dim_user"));
        assertTrue(exception.getMessage().contains("已存在同名规则"));
        verify(qualityRuleDao, never()).insert(any(QualityRulePO.class));
    }

    @Test
    void batchGenerateRejectsBlankTableListAndInvalidThresholds() {
        DataQualityRuleBatchGenerateRequest noTables = validRequest(Collections.emptyList());
        ServiceException noTablesError = assertThrows(ServiceException.class,
                () -> service.batchGenerateRules(user(), 1001L, noTables));
        assertTrue(noTablesError.getMessage().contains("请选择需要配置规则的模型"));

        DataQualityRuleBatchGenerateRequest invalidThresholds = validRequest(
                Collections.singletonList("table-1"));
        invalidThresholds.setThresholds(Collections.singletonList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0")));
        when(qualityMetadataDao.queryPublishedTablesByIds(anyLong(), anyList()))
                .thenReturn(Collections.singletonList(published("table-1", "dim_order", "owner-1")));
        when(dataSourceDao.queryById(10)).thenReturn(dataSource());
        when(qualityRuleDao.queryByDimensionTableId(1001L, "table-1"))
                .thenReturn(Collections.emptyList());
        ServiceException thresholdError = assertThrows(ServiceException.class,
                () -> service.batchGenerateRules(user(), 1001L, invalidThresholds));
        assertTrue(thresholdError.getMessage().contains("dim_order"));
        assertTrue(thresholdError.getMessage().contains("阈值"));
        verify(qualityRuleDao, never()).insert(any(QualityRulePO.class));
    }

    private static DataQualityRuleBatchGenerateRequest validRequest(List<String> tableIds) {
        DataQualityRuleBatchGenerateRequest request = new DataQualityRuleBatchGenerateRequest();
        request.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        request.setThresholds(new ArrayList<>(Arrays.asList(
                threshold(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                threshold(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"))));
        request.setEnabled(true);
        request.setDimensionTableIds(tableIds);
        return request;
    }

    private static DataQualityRuleRequest.Threshold threshold(DataQualityThresholdLevel level,
                                                              DataQualityComparisonOperator operator,
                                                              String value) {
        DataQualityRuleRequest.Threshold threshold = new DataQualityRuleRequest.Threshold();
        threshold.setLevel(level);
        threshold.setOperator(operator);
        threshold.setValue(value);
        return threshold;
    }

    private static PublishedQualityTableRow published(String id, String name, String owner) {
        PublishedQualityTableRow row = new PublishedQualityTableRow();
        row.setDimensionTableId(id);
        row.setDimensionTableName(name);
        row.setTargetTable(name);
        row.setDatasourceId(10);
        row.setDatasourceName("Doris");
        row.setDatabaseName("warehouse");
        row.setTableOwner(owner);
        row.setPublishId("publish-" + id);
        return row;
    }

    private static DataSource dataSource() {
        DataSource dataSource = new DataSource();
        dataSource.setId(10);
        dataSource.setProjectCode(1001L);
        dataSource.setType(DbType.DORIS);
        return dataSource;
    }

    private static User user() {
        User user = new User();
        user.setId(7);
        user.setUserName("tester");
        return user;
    }
}
