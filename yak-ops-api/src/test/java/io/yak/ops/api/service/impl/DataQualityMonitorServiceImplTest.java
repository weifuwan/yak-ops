package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.SchedulerService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.api.validator.TenantExistValidator;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.common.enums.DataQualityRunMode;
import io.yak.ops.common.enums.WarningType;
import io.yak.ops.common.enums.WorkflowExecutionTypeEnum;
import io.yak.ops.dao.AlertDao;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.entity.QualityMonitorSettingPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.AlertGroupDao;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.ScheduleDao;
import io.yak.ops.dao.repository.TaskDefinitionDao;
import io.yak.ops.dao.repository.WorkflowDefinitionDao;
import io.yak.ops.dao.repository.WorkflowInstanceDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;
import io.yak.ops.dao.repository.quality.QualityMonitorSettingDao;
import io.yak.ops.dao.repository.quality.QualityRuleTemplateDao;
import io.yak.ops.spi.enums.DbType;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class DataQualityMonitorServiceImplTest {

    private static final long PROJECT_CODE = 1001L;

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityMetadataDao qualityMetadataDao;
    @Mock
    private QualityMonitorDao qualityMonitorDao;
    @Mock
    private QualityMonitorRuleDao qualityMonitorRuleDao;
    @Mock
    private QualityMonitorSettingDao qualityMonitorSettingDao;
    @Mock
    private QualityRuleTemplateDao qualityRuleTemplateDao;
    @Mock
    private QualityExecutionDao qualityExecutionDao;
    @Mock
    private DataSourceDao dataSourceDao;
    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;
    @Mock
    private WorkflowInstanceDao workflowInstanceDao;
    @Mock
    private TaskDefinitionDao taskDefinitionDao;
    @Mock
    private ScheduleDao scheduleDao;
    @Mock
    private AlertDao alertDao;
    @Mock
    private AlertGroupDao alertGroupDao;
    @Mock
    private WorkflowDefinitionService workflowDefinitionService;
    @Mock
    private SchedulerService schedulerService;
    @Mock
    private ExecutorService executorService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private TenantExistValidator tenantExistValidator;

    @InjectMocks
    private DataQualityMonitorServiceImpl service;

    @Test
    void createRejectsDimensionTableWithoutSuccessfulPublish() {
        when(qualityMonitorDao.queryByName(PROJECT_CODE, "订单质量", null)).thenReturn(null);
        when(qualityMetadataDao.queryPublishedTable(PROJECT_CODE, "table-1")).thenReturn(null);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createMonitor(user(), PROJECT_CODE, validRequest()));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(workflowDefinitionService, never()).createWorkflowDefinition(any(), anyLong(), anyString(),
                anyString(), anyString(), anyString(), anyInt(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void createRejectsUnavailableRuleTemplateReference() {
        when(qualityMonitorDao.queryByName(PROJECT_CODE, "订单质量", null)).thenReturn(null);
        when(qualityMetadataDao.queryPublishedTable(PROJECT_CODE, "table-1")).thenReturn(publishedTable());
        DataSource dataSource = new DataSource();
        dataSource.setId(100);
        dataSource.setProjectCode(PROJECT_CODE);
        dataSource.setName("Doris");
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryByIdAndProjectCode(100, PROJECT_CODE)).thenReturn(dataSource);
        when(qualityRuleTemplateDao.queryByIdAndProjectCode(999L, PROJECT_CODE)).thenReturn(null);
        DataQualityMonitorRequest request = validRequest();
        request.getRules().get(0).setTemplateId(999L);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createMonitor(user(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(qualityMonitorDao, never()).insert(any(QualityMonitorPO.class));
    }

    @Test
    void createBuildsPublishedTargetSnapshotAndHiddenWorkflow() {
        when(qualityMonitorDao.queryByName(PROJECT_CODE, "订单质量", null)).thenReturn(null);
        PublishedQualityTableRow published = publishedTable();
        when(qualityMetadataDao.queryPublishedTable(PROJECT_CODE, "table-1")).thenReturn(published);
        DataSource dataSource = new DataSource();
        dataSource.setId(100);
        dataSource.setProjectCode(PROJECT_CODE);
        dataSource.setName("Doris");
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryByIdAndProjectCode(100, PROJECT_CODE)).thenReturn(dataSource);

        AtomicReference<QualityMonitorPO> stored = new AtomicReference<>();
        doAnswer(invocation -> {
            QualityMonitorPO monitor = invocation.getArgument(0);
            if (monitor.getId() == null) {
                monitor.setId(5L);
            }
            stored.set(monitor);
            return 1;
        }).when(qualityMonitorDao).insert(any(QualityMonitorPO.class));
        when(qualityMonitorDao.updateById(any(QualityMonitorPO.class))).thenReturn(true);
        when(workflowDefinitionService.createWorkflowDefinition(
                any(), eq(PROJECT_CODE), anyString(), anyString(), anyString(), anyString(),
                anyInt(), anyString(), anyString(), anyString(), any()))
                .thenReturn(workflow());
        when(qualityMonitorRuleDao.queryByMonitorId(5L)).thenReturn(Collections.singletonList(savedRule()));
        when(qualityMonitorSettingDao.queryByMonitorId(5L)).thenReturn(defaultSetting());
        when(qualityMonitorDao.queryByIdAndProjectCode(5L, PROJECT_CODE)).thenAnswer(inv -> stored.get());
        when(qualityMetadataDao.queryLatestPublishIds(eq(PROJECT_CODE), any()))
                .thenReturn(Collections.singletonMap("table-1", "publish-1"));

        DataQualityMonitorVO result = service.createMonitor(user(), PROJECT_CODE, validRequest());

        assertNotNull(result);
        assertEquals(5L, result.getId().longValue());
        assertEquals(Boolean.FALSE, result.getEnabled());
        assertTrue(result.getWhereClause().isEmpty() == false);
        assertNotNull(stored.get().getTaskCode());
        ArgumentCaptor<String> taskJson = ArgumentCaptor.forClass(String.class);
        verify(workflowDefinitionService).createWorkflowDefinition(
                any(), eq(PROJECT_CODE), eq("data_quality_" + stored.get().getTaskCode()),
                anyString(), eq("[]"), eq("[]"), eq(0), anyString(), taskJson.capture(),
                eq("{}"), eq(WorkflowExecutionTypeEnum.SERIAL_DISCARD));
        assertTrue(taskJson.getValue().contains("\"taskType\":\"DATA_QUALITY\""));
        assertTrue(taskJson.getValue().contains("\"monitorId\":5"));
        assertTrue(taskJson.getValue().contains("\"publishId\":\"publish-1\""));
    }

    @Test
    void createRejectsUnknownTenantCode() {
        when(qualityMonitorDao.queryByName(PROJECT_CODE, "订单质量", null)).thenReturn(null);
        when(qualityMetadataDao.queryPublishedTable(PROJECT_CODE, "table-1")).thenReturn(publishedTable());
        DataSource dataSource = new DataSource();
        dataSource.setId(100);
        dataSource.setProjectCode(PROJECT_CODE);
        dataSource.setName("Doris");
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryByIdAndProjectCode(100, PROJECT_CODE)).thenReturn(dataSource);
        doThrow(new IllegalArgumentException("Tenant: [missing] not exists"))
                .when(tenantExistValidator).validate("missing");
        DataQualityMonitorRequest request = validRequest();
        request.getSettings().setTenantCode("missing");

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createMonitor(user(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(qualityMonitorDao, never()).insert(any(QualityMonitorPO.class));
    }

    @Test
    void createRejectsAlertGroupWithoutChannels() {
        when(qualityMonitorDao.queryByName(PROJECT_CODE, "订单质量", null)).thenReturn(null);
        when(qualityMetadataDao.queryPublishedTable(PROJECT_CODE, "table-1")).thenReturn(publishedTable());
        DataSource dataSource = new DataSource();
        dataSource.setId(100);
        dataSource.setProjectCode(PROJECT_CODE);
        dataSource.setName("Doris");
        dataSource.setType(DbType.DORIS);
        when(dataSourceDao.queryByIdAndProjectCode(100, PROJECT_CODE)).thenReturn(dataSource);
        when(alertGroupDao.queryById(9)).thenReturn(new io.yak.ops.dao.entity.AlertGroup());
        when(alertDao.listInstanceByAlertGroupId(9)).thenReturn(Collections.emptyList());
        DataQualityMonitorRequest request = validRequest();
        request.getSettings().setWarningType(WarningType.FAILURE);
        request.getSettings().setWarningGroupId(9);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createMonitor(user(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(qualityMonitorDao, never()).insert(any(QualityMonitorPO.class));
    }

    @Test
    void updateRejectsEnabledMonitorWithWorkflowEditError() {
        QualityMonitorPO monitor = existingMonitor();
        monitor.setEnabled(true);
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(5L, PROJECT_CODE)).thenReturn(monitor);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.updateMonitor(user(), PROJECT_CODE, 5L, validRequest()));

        assertEquals(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT.getCode(), exception.getCode());
        verify(qualityMetadataDao, never()).queryPublishedTable(anyLong(), anyString());
    }

    @Test
    void enableRejectsActiveExecutionBeforeOnliningWorkflow() {
        QualityMonitorPO monitor = existingMonitor();
        when(qualityMonitorDao.queryByIdAndProjectCodeForUpdate(5L, PROJECT_CODE)).thenReturn(monitor);
        when(qualityExecutionDao.existsActiveByMonitorId(PROJECT_CODE, 5L)).thenReturn(true);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.enableMonitor(user(), PROJECT_CODE, 5L));

        assertEquals(Status.WORKFLOW_INSTANCE_EXIST.getCode(), exception.getCode());
        verify(workflowDefinitionService, never()).onlineWorkflowDefinition(any(), anyLong(), anyLong());
    }

    private static User user() {
        User user = new User();
        user.setId(1);
        user.setUserName("tester");
        return user;
    }

    private static DataQualityMonitorRequest validRequest() {
        DataQualityMonitorRequest request = new DataQualityMonitorRequest();
        request.setMonitorName("订单质量");
        request.setDimensionTableId("table-1");
        request.setWhereClause("status = 'PAID'");
        DataQualityMonitorRequest.Rule rule = new DataQualityMonitorRequest.Rule();
        rule.setTemplateCode("TABLE_ROW_COUNT");
        rule.setRuleName("行数");
        rule.setRuleType(DataQualityRuleType.TABLE_ROW_COUNT);
        rule.setRuleScope(DataQualityRuleScope.TABLE);
        rule.setComparisonOperator(DataQualityComparisonOperator.GT);
        rule.setThreshold(BigDecimal.ZERO);
        rule.setEnabled(true);
        request.setRules(Collections.singletonList(rule));
        DataQualityMonitorRequest.Settings settings = new DataQualityMonitorRequest.Settings();
        settings.setRunMode(DataQualityRunMode.MANUAL);
        request.setSettings(settings);
        return request;
    }

    private static PublishedQualityTableRow publishedTable() {
        PublishedQualityTableRow row = new PublishedQualityTableRow();
        row.setDimensionTableId("table-1");
        row.setDimensionTableName("dim_order");
        row.setTableCnName("订单维度");
        row.setPublishId("publish-1");
        row.setDatasourceId(100);
        row.setDatasourceName("Doris");
        row.setDatabaseName("warehouse");
        row.setTargetTable("dim_order");
        return row;
    }

    private static DimensionTableFieldPO field(String name) {
        DimensionTableFieldPO field = new DimensionTableFieldPO();
        field.setFieldName(name);
        return field;
    }

    private static QualityMonitorPO existingMonitor() {
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setId(5L);
        monitor.setProjectCode(PROJECT_CODE);
        monitor.setMonitorName("订单质量");
        monitor.setDimensionTableId("table-1");
        monitor.setPublishId("publish-1");
        monitor.setDatasourceId(100);
        monitor.setDatasourceName("Doris");
        monitor.setDatabaseName("warehouse");
        monitor.setTableName("dim_order");
        monitor.setOwner("tester");
        monitor.setEnabled(false);
        monitor.setTaskCode(20001L);
        monitor.setWorkflowDefinitionCode(30001L);
        monitor.setRevision(1);
        monitor.setLastResult(DataQualityCheckResult.NOT_RUN);
        return monitor;
    }

    private static QualityMonitorRulePO savedRule() {
        QualityMonitorRulePO rule = new QualityMonitorRulePO();
        rule.setId(11L);
        rule.setMonitorId(5L);
        rule.setTemplateCode("TABLE_ROW_COUNT");
        rule.setRuleName("行数");
        rule.setRuleType(DataQualityRuleType.TABLE_ROW_COUNT);
        rule.setRuleScope(DataQualityRuleScope.TABLE);
        rule.setQualityDimension("完整性");
        rule.setComparisonOperator(DataQualityComparisonOperator.GT);
        rule.setThresholdValue(BigDecimal.ZERO);
        rule.setEnabled(true);
        rule.setSortOrder(0);
        return rule;
    }

    private static QualityMonitorSettingPO defaultSetting() {
        QualityMonitorSettingPO setting = new QualityMonitorSettingPO();
        setting.setMonitorId(5L);
        setting.setRunMode(DataQualityRunMode.MANUAL);
        setting.setRuleFailureAction(io.yak.ops.common.enums.DataQualityRuleFailureAction.CONTINUE);
        setting.setWarningType(io.yak.ops.common.enums.WarningType.NONE);
        setting.setWorkerGroup("default");
        setting.setTenantCode("default");
        return setting;
    }

    private static WorkflowDefinition workflow() {
        WorkflowDefinition workflow = new WorkflowDefinition();
        workflow.setCode(30001L);
        workflow.setProjectCode(PROJECT_CODE);
        workflow.setName("data_quality_20001");
        workflow.setVersion(1);
        workflow.setReleaseState(io.yak.ops.common.enums.ReleaseState.OFFLINE);
        return workflow;
    }
}
