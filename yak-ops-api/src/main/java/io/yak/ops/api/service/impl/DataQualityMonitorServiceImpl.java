package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.ScheduleParam;
import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.dto.workflow.WorkflowTriggerRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityMonitorService;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.SchedulerService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.validator.TenantExistValidator;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityMonitorRuleVO;
import io.yak.ops.api.vo.DataQualityMonitorSettingVO;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.api.vo.DataQualityTaskParamsVO;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.CommandType;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.common.enums.DataQualityRunMode;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.common.enums.FailureStrategy;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.Priority;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskDependType;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.TimeoutFlag;
import io.yak.ops.common.enums.WarningType;
import io.yak.ops.common.enums.WorkflowExecutionStatus;
import io.yak.ops.common.enums.WorkflowExecutionTypeEnum;
import io.yak.ops.common.utils.CodeGenerateUtils;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.AlertDao;
import io.yak.ops.dao.entity.AlertGroup;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.entity.QualityMonitorSettingPO;
import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.entity.Schedule;
import io.yak.ops.dao.entity.TaskDefinition;
import io.yak.ops.dao.entity.TaskDefinitionLog;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowTaskRelationLog;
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
import io.yak.ops.plugin.task.dataquality.DataQualityParameters;
import io.yak.ops.plugin.task.dataquality.DataQualitySqlCompiler;
import io.yak.ops.service.cron.CronUtils;

import org.apache.commons.lang3.StringUtils;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataQualityMonitorServiceImpl implements DataQualityMonitorService {

    private static final String TASK_TYPE = "DATA_QUALITY";
    private static final String QUALITY_EXECUTION_NO = "qualityExecutionNo";
    private static final String DEFAULT_WORKER_GROUP = "default";
    private static final String DEFAULT_TENANT_CODE = "default";
    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 300;

    private final ProjectService projectService;
    private final QualityMetadataDao qualityMetadataDao;
    private final QualityMonitorDao qualityMonitorDao;
    private final QualityMonitorRuleDao qualityMonitorRuleDao;
    private final QualityMonitorSettingDao qualityMonitorSettingDao;
    private final QualityRuleTemplateDao qualityRuleTemplateDao;
    private final QualityExecutionDao qualityExecutionDao;
    private final DataSourceDao dataSourceDao;
    private final WorkflowDefinitionDao workflowDefinitionDao;
    private final WorkflowInstanceDao workflowInstanceDao;
    private final TaskDefinitionDao taskDefinitionDao;
    private final ScheduleDao scheduleDao;
    private final AlertDao alertDao;
    private final AlertGroupDao alertGroupDao;
    private final WorkflowDefinitionService workflowDefinitionService;
    private final SchedulerService schedulerService;
    private final ExecutorService executorService;
    private final PlatformTransactionManager transactionManager;
    private final TenantExistValidator tenantExistValidator;

    @Override
    public PageInfo<DataQualityMonitorVO> listMonitors(User user, long projectCode, int pageNo, int pageSize,
                                                       String keyword, Boolean enabled,
                                                       DataQualityCheckResult lastResult,
                                                       String dimensionTableId) {
        authorizeRead(user, projectCode);
        IPage<QualityMonitorPO> page = qualityMonitorDao.queryPage(
                new Page<QualityMonitorPO>(pageNo, pageSize), projectCode,
                StringUtils.trimToNull(keyword), enabled, lastResult, StringUtils.trimToNull(dimensionTableId));
        List<String> tableIds = new ArrayList<>();
        for (QualityMonitorPO monitor : page.getRecords()) {
            if (StringUtils.isNotBlank(monitor.getDimensionTableId())
                    && !tableIds.contains(monitor.getDimensionTableId())) {
                tableIds.add(monitor.getDimensionTableId());
            }
        }
        Map<String, String> latestPublishes = qualityMetadataDao.queryLatestPublishIds(projectCode, tableIds);
        Set<Long> activeMonitorIds = new HashSet<>(qualityExecutionDao.queryActiveMonitorIds(projectCode));
        List<DataQualityMonitorVO> rows = new ArrayList<>(page.getRecords().size());
        for (QualityMonitorPO monitor : page.getRecords()) {
            rows.add(toMonitorVO(monitor, null, null, latestPublishes.get(monitor.getDimensionTableId()), null,
                    activeMonitorIds.contains(monitor.getId())));
        }
        PageInfo<DataQualityMonitorVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataQualityMonitorVO getMonitor(User user, long projectCode, long monitorId) {
        authorizeRead(user, projectCode);
        QualityMonitorPO monitor = requireMonitor(projectCode, monitorId);
        return detailVO(projectCode, monitor);
    }

    @Override
    public DataQualityMonitorVO createMonitor(User user, long projectCode, DataQualityMonitorRequest request) {
        authorizeWrite(user, projectCode);
        validateRequestBasics(request);
        requireUniqueName(projectCode, request.getMonitorName().trim(), null);
        PublishedQualityTableRow published = requirePublishedTable(projectCode, request.getDimensionTableId());
        DataSource dataSource = requireDatasource(projectCode, published.getDatasourceId());
        List<DimensionTableFieldPO> fields = qualityMetadataDao.queryFields(
                projectCode, request.getDimensionTableId());
        String whereClause = validateWhereClause(projectCode, published, dataSource, request.getWhereClause());
        List<QualityMonitorRulePO> rules = validateAndBuildRules(projectCode, request.getRules(), fields,
                published, dataSource, whereClause);
        QualityMonitorSettingPO setting = validateAndBuildSettings(request.getSettings());
        Date now = new Date();
        String actor = actor(user);

        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setProjectCode(projectCode);
        monitor.setMonitorName(request.getMonitorName().trim());
        monitor.setDescription(trimToNull(request.getDescription()));
        applyPublishedTarget(monitor, published, dataSource);
        monitor.setWhereClause(whereClause);
        monitor.setOwner(resolveOwner(request.getOwner(), user));
        monitor.setEnabled(false);
        monitor.setTaskCode(CodeGenerateUtils.genCode());
        monitor.setWorkflowDefinitionCode(0L);
        monitor.setRevision(1);
        monitor.setLastResult(DataQualityCheckResult.NOT_RUN);
        monitor.setCreatedBy(actor);
        monitor.setUpdatedBy(actor);
        monitor.setCreateTime(now);
        monitor.setUpdateTime(now);

        new TransactionTemplate(transactionManager).execute(status -> {
            qualityMonitorDao.insert(monitor);
            saveRules(monitor.getId(), rules, actor, now);
            setting.setMonitorId(monitor.getId());
            setting.setCreateTime(now);
            setting.setUpdateTime(now);
            qualityMonitorSettingDao.insert(setting);

            DataQualityTaskParamsVO snapshot = buildTaskParams(monitor, rules, setting, dataSource);
            WorkflowDefinition workflow = createHiddenWorkflow(user, projectCode, monitor, snapshot, setting);
            monitor.setWorkflowDefinitionCode(workflow.getCode());
            monitor.setUpdateTime(new Date());
            monitor.setUpdatedBy(actor);
            if (!qualityMonitorDao.updateById(monitor)) {
                throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
            }
            return null;
        });
        if (Boolean.TRUE.equals(request.getEnabled())) {
            try {
                enableMonitor(user, projectCode, monitor.getId());
            } catch (RuntimeException exception) {
                cleanupCreatedMonitor(user, projectCode, monitor, exception);
                throw exception;
            }
        }
        return detailVO(projectCode, requireMonitor(projectCode, monitor.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityMonitorVO updateMonitor(User user, long projectCode, long monitorId,
                                              DataQualityMonitorRequest request) {
        authorizeWrite(user, projectCode);
        validateRequestBasics(request);
        QualityMonitorPO monitor = requireMonitorForUpdate(projectCode, monitorId);
        ensureMonitorEditable(monitor);
        if (request.getExpectedRevision() == null
                || !Objects.equals(request.getExpectedRevision(), monitor.getRevision())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
        }
        requireUniqueName(projectCode, request.getMonitorName().trim(), monitorId);
        ensureStopped(monitor);
        PublishedQualityTableRow published = requirePublishedTable(projectCode, request.getDimensionTableId());
        DataSource dataSource = requireDatasource(projectCode, published.getDatasourceId());
        List<DimensionTableFieldPO> fields = qualityMetadataDao.queryFields(
                projectCode, request.getDimensionTableId());
        String whereClause = validateWhereClause(projectCode, published, dataSource, request.getWhereClause());
        List<QualityMonitorRulePO> rules = validateAndBuildRules(projectCode, request.getRules(), fields,
                published, dataSource, whereClause);
        QualityMonitorSettingPO setting = validateAndBuildSettings(request.getSettings());
        Date now = new Date();
        String actor = actor(user);

        monitor.setMonitorName(request.getMonitorName().trim());
        monitor.setDescription(trimToNull(request.getDescription()));
        applyPublishedTarget(monitor, published, dataSource);
        monitor.setWhereClause(whereClause);
        monitor.setOwner(resolveOwner(request.getOwner(), user));
        monitor.setUpdatedBy(actor);
        monitor.setUpdateTime(now);
        monitor.setRevision((monitor.getRevision() == null ? 0 : monitor.getRevision()) + 1);
        if (!qualityMonitorDao.updateById(monitor)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedRevision");
        }
        qualityMonitorRuleDao.deleteByMonitorId(monitorId);
        saveRules(monitorId, rules, actor, now);
        qualityMonitorSettingDao.deleteByMonitorId(monitorId);
        setting.setMonitorId(monitorId);
        setting.setCreateTime(now);
        setting.setUpdateTime(now);
        qualityMonitorSettingDao.insert(setting);

        DataQualityTaskParamsVO snapshot = buildTaskParams(monitor, rules, setting, dataSource);
        updateHiddenWorkflow(user, projectCode, monitor, snapshot, setting);
        return detailVO(projectCode, requireMonitor(projectCode, monitorId));
    }

    @Override
    public DataQualityMonitorVO enableMonitor(User user, long projectCode, long monitorId) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = new TransactionTemplate(transactionManager).execute(status -> {
            QualityMonitorPO locked = requireMonitorForUpdate(projectCode, monitorId);
            if (Boolean.TRUE.equals(locked.getEnabled())) {
                return locked;
            }
            ensureStopped(locked);
            return locked;
        });
        if (monitor == null) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        if (Boolean.TRUE.equals(monitor.getEnabled())) {
            return detailVO(projectCode, monitor);
        }
        List<QualityMonitorRulePO> rules = qualityMonitorRuleDao.queryByMonitorId(monitorId);
        QualityMonitorSettingPO setting = requireSetting(monitorId);
        DataSource dataSource = requireDatasource(projectCode, monitor.getDatasourceId());
        enableInternal(user, projectCode, monitor, rules, setting, dataSource);
        return detailVO(projectCode, requireMonitor(projectCode, monitorId));
    }

    @Override
    public DataQualityMonitorVO disableMonitor(User user, long projectCode, long monitorId) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = new TransactionTemplate(transactionManager).execute(status -> {
            QualityMonitorPO locked = requireMonitorForUpdate(projectCode, monitorId);
            if (!Boolean.TRUE.equals(locked.getEnabled())
                    && isWorkflowOffline(locked.getWorkflowDefinitionCode())) {
                return locked;
            }
            ensureStopped(locked);
            if (Boolean.TRUE.equals(locked.getEnabled())) {
                locked.setEnabled(false);
                locked.setUpdatedBy(actor(user));
                locked.setUpdateTime(new Date());
                if (!qualityMonitorDao.updateById(locked)) {
                    throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
                }
            }
            return locked;
        });
        if (monitor == null) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        if (!isWorkflowOffline(monitor.getWorkflowDefinitionCode())) {
            schedulerService.offlineSchedulerByWorkflowCode(monitor.getWorkflowDefinitionCode());
            workflowDefinitionService.offlineWorkflowDefinition(
                    user, projectCode, monitor.getWorkflowDefinitionCode());
        }
        return detailVO(projectCode, requireMonitor(projectCode, monitorId));
    }

    @Override
    public DataQualityExecutionVO runMonitor(User user, long projectCode, long monitorId) {
        authorizeWrite(user, projectCode);
        ManualRunAdmission admission = new TransactionTemplate(transactionManager).execute(status -> {
            QualityMonitorPO monitor = requireMonitorForUpdate(projectCode, monitorId);
            if (!Boolean.TRUE.equals(monitor.getEnabled())) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "enabled");
            }
            WorkflowDefinition workflow = requireWorkflow(projectCode, monitor.getWorkflowDefinitionCode());
            if (workflow.getReleaseState() != ReleaseState.ONLINE) {
                throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_RELEASE,
                        workflow.getName(), workflow.getVersion());
            }
            long enabledRules = qualityMonitorRuleDao.countEnabledByMonitorId(monitorId);
            if (enabledRules <= 0) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "rules");
            }
            if (qualityExecutionDao.existsActiveByMonitorId(projectCode, monitorId)
                    || !workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                            monitor.getWorkflowDefinitionCode(),
                            WorkflowExecutionStatus.NOT_TERMINAL_STATES).isEmpty()) {
                throw new ServiceException(Status.WORKFLOW_INSTANCE_EXIST, monitor.getWorkflowDefinitionCode());
            }
            QualityMonitorSettingPO setting = requireSetting(monitorId);
            WarningType warningType = setting.getWarningType() == null
                    ? WarningType.NONE
                    : setting.getWarningType();
            Integer warningGroupId = warningType == WarningType.NONE ? null : setting.getWarningGroupId();
            String workerGroup = defaultIfBlank(setting.getWorkerGroup(), DEFAULT_WORKER_GROUP);
            String tenantCode = defaultIfBlank(setting.getTenantCode(), DEFAULT_TENANT_CODE);
            validateTenantCode(tenantCode);
            Date now = new Date();
            QualityExecutionPO created = new QualityExecutionPO();
            created.setProjectCode(projectCode);
            created.setExecutionNo(generateExecutionNo());
            created.setMonitorId(monitor.getId());
            created.setMonitorName(monitor.getMonitorName());
            created.setDimensionTableId(monitor.getDimensionTableId());
            created.setPublishId(monitor.getPublishId());
            created.setDatasourceId(monitor.getDatasourceId());
            created.setDatasourceName(monitor.getDatasourceName());
            created.setDatabaseName(monitor.getDatabaseName());
            created.setTableName(monitor.getTableName());
            created.setTriggerType(DataQualityTriggerType.MANUAL);
            created.setExecutionStatus(DataQualityExecutionStatus.WAITING);
            created.setCheckResult(DataQualityCheckResult.RUNNING);
            created.setTotalRules((int) enabledRules);
            created.setPassedRules(0);
            created.setFailedRules(0);
            created.setErrorRules(0);
            created.setNotRunRules(0);
            created.setOperatorName(actor(user));
            created.setQueuedAt(now);
            created.setCreateTime(now);
            created.setUpdateTime(now);
            qualityExecutionDao.insert(created);
            return new ManualRunAdmission(
                    created, monitor.getWorkflowDefinitionCode(), warningType, warningGroupId,
                    workerGroup, tenantCode);
        });
        if (admission == null) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        QualityExecutionPO execution = admission.execution;
        Map<String, String> startParams = new HashMap<>();
        startParams.put(QUALITY_EXECUTION_NO, execution.getExecutionNo());
        Integer workflowInstanceId;
        try {
            WorkflowTriggerRequest triggerRequest = WorkflowTriggerRequest.builder()
                    .loginUser(user)
                    .projectCode(projectCode)
                    .workflowDefinitionCode(admission.workflowDefinitionCode)
                    .failureStrategy(FailureStrategy.END)
                    .taskDependType(TaskDependType.TASK_POST)
                    .execType(CommandType.START_PROCESS)
                    .warningType(admission.warningType)
                    .warningGroupId(admission.warningGroupId)
                    .workflowInstancePriority(Priority.MEDIUM)
                    .workerGroup(admission.workerGroup)
                    .tenantCode(admission.tenantCode)
                    .environmentCode(-1L)
                    .startParamList(JSONUtils.toJsonString(startParams))
                    .dryRun(Flag.NO)
                    .build();
            workflowInstanceId = executorService.triggerWorkflowDefinition(triggerRequest);
            if (workflowInstanceId == null || workflowInstanceId <= 0) {
                throw new IllegalStateException("Quality workflow trigger returned no instance id");
            }
        } catch (RuntimeException exception) {
            Date finishedAt = new Date();
            String errorMessage = truncate(message(exception), 1000);
            boolean markedFailed = qualityExecutionDao.markFailedIfUnlinked(
                    execution.getId(), projectCode, finishedAt,
                    Math.max(0L, finishedAt.getTime() - execution.getQueuedAt().getTime()),
                    errorMessage, finishedAt);
            log.warn(
                    "Manual DATA_QUALITY run failed to trigger workflow, executionNo={}, monitorId={}, markedFailed={}",
                    execution.getExecutionNo(), monitorId, markedFailed, exception);
            if (exception instanceof ServiceException) {
                throw exception;
            }
            throw new ServiceException("Failed to trigger quality workflow", exception);
        }
        try {
            qualityExecutionDao.updateWorkflowInstanceId(
                    execution.getId(), projectCode, workflowInstanceId, new Date());
        } catch (RuntimeException exception) {
            log.warn("Could not link workflow instance to quality execution, executionNo={}, workflowInstanceId={}",
                    execution.getExecutionNo(), workflowInstanceId, exception);
        }
        execution.setWorkflowInstanceId(workflowInstanceId);
        QualityExecutionPO refreshed = qualityExecutionDao.queryByIdAndProjectCode(
                execution.getId(), projectCode);
        if (refreshed != null) {
            execution = refreshed;
        }
        return DataQualityExecutionServiceImpl.toExecutionVO(execution);
    }

    @Override
    public void deleteMonitor(User user, long projectCode, long monitorId) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = new TransactionTemplate(transactionManager).execute(status -> {
            QualityMonitorPO locked = requireMonitorForUpdate(projectCode, monitorId);
            if (Boolean.TRUE.equals(locked.getEnabled())) {
                throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT,
                        locked.getMonitorName());
            }
            ensureStopped(locked);
            return locked;
        });
        if (monitor == null) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(monitor.getWorkflowDefinitionCode())
                .orElse(null);
        if (workflow != null) {
            if (workflow.getProjectCode() != projectCode) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            if (workflow.getReleaseState() == ReleaseState.ONLINE) {
                throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getName());
            }
            schedulerService.offlineSchedulerByWorkflowCode(monitor.getWorkflowDefinitionCode());
        }
        new TransactionTemplate(transactionManager).execute(status -> {
            if (workflow != null) {
                workflowDefinitionService.deleteWorkflowDefinitionByCode(
                        user, monitor.getWorkflowDefinitionCode());
            }
            qualityMonitorRuleDao.deleteByMonitorId(monitorId);
            qualityMonitorSettingDao.deleteByMonitorId(monitorId);
            if (!qualityMonitorDao.deleteById(monitorId)) {
                throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
            }
            return null;
        });
    }

    @Override
    public DataQualityTaskParamsVO getTaskParams(User user, long projectCode, long monitorId) {
        authorizeRead(user, projectCode);
        QualityMonitorPO monitor = requireMonitor(projectCode, monitorId);
        List<QualityMonitorRulePO> rules = qualityMonitorRuleDao.queryByMonitorId(monitorId);
        QualityMonitorSettingPO setting = qualityMonitorSettingDao.queryByMonitorId(monitorId);
        DataSource dataSource = requireDatasource(projectCode, monitor.getDatasourceId());
        return buildTaskParams(monitor, rules, setting, dataSource);
    }

    private void enableInternal(User user, long projectCode, QualityMonitorPO monitor,
                                List<QualityMonitorRulePO> rules, QualityMonitorSettingPO setting,
                                DataSource dataSource) {
        if (rules == null || rules.stream().filter(rule -> !Boolean.FALSE.equals(rule.getEnabled())).count() == 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "rules");
        }
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(
                projectCode, monitor.getDimensionTableId());
        if (published == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "dimensionTableId");
        }
        validateMonitorSnapshot(monitor, rules, dataSource);
        validateTenantCode(defaultIfBlank(setting.getTenantCode(), DEFAULT_TENANT_CODE));
        if (setting.getRunMode() == DataQualityRunMode.SCHEDULE) {
            validateScheduleSetting(setting);
        }
        ensureStopped(monitor);
        workflowDefinitionService.onlineWorkflowDefinition(
                user, projectCode, monitor.getWorkflowDefinitionCode());
        try {
            if (setting.getRunMode() == DataQualityRunMode.SCHEDULE) {
                syncSchedule(user, projectCode, monitor, setting);
            }
            monitor.setEnabled(true);
            monitor.setUpdatedBy(actor(user));
            monitor.setUpdateTime(new Date());
            if (!qualityMonitorDao.updateById(monitor)) {
                throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
            }
        } catch (RuntimeException exception) {
            compensateEnableFailure(user, projectCode, monitor.getWorkflowDefinitionCode(), exception);
            throw exception;
        }
    }

    private void cleanupCreatedMonitor(User user, long projectCode, QualityMonitorPO monitor,
                                       RuntimeException original) {
        try {
            if (monitor.getWorkflowDefinitionCode() > 0) {
                schedulerService.offlineSchedulerByWorkflowCode(monitor.getWorkflowDefinitionCode());
                WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(
                        monitor.getWorkflowDefinitionCode()).orElse(null);
                if (workflow != null && workflow.getReleaseState() == ReleaseState.ONLINE) {
                    workflowDefinitionService.offlineWorkflowDefinition(
                            user, projectCode, monitor.getWorkflowDefinitionCode());
                }
            }
            new TransactionTemplate(transactionManager).execute(status -> {
                if (monitor.getWorkflowDefinitionCode() > 0) {
                    WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(
                            monitor.getWorkflowDefinitionCode()).orElse(null);
                    if (workflow != null) {
                        workflowDefinitionService.deleteWorkflowDefinitionByCode(
                                user, monitor.getWorkflowDefinitionCode());
                    }
                }
                qualityMonitorRuleDao.deleteByMonitorId(monitor.getId());
                qualityMonitorSettingDao.deleteByMonitorId(monitor.getId());
                qualityMonitorDao.deleteById(monitor.getId());
                return null;
            });
        } catch (RuntimeException cleanupError) {
            original.addSuppressed(cleanupError);
            log.warn("Could not clean up quality monitor after enable failure, monitorId={}",
                    monitor.getId(), cleanupError);
        }
    }

    private void compensateEnableFailure(User user, long projectCode, long workflowDefinitionCode,
                                         RuntimeException original) {
        try {
            schedulerService.offlineSchedulerByWorkflowCode(workflowDefinitionCode);
        } catch (RuntimeException exception) {
            original.addSuppressed(exception);
            log.warn("Could not offline quality schedule after enable failure, workflowCode={}",
                    workflowDefinitionCode, exception);
        }
        try {
            workflowDefinitionService.offlineWorkflowDefinition(user, projectCode, workflowDefinitionCode);
        } catch (RuntimeException exception) {
            original.addSuppressed(exception);
            log.warn("Could not offline quality workflow after enable failure, workflowCode={}",
                    workflowDefinitionCode, exception);
        }
    }

    private void validateTenantCode(String tenantCode) {
        try {
            tenantExistValidator.validate(tenantCode);
        } catch (IllegalArgumentException exception) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "tenantCode");
        }
    }

    private void syncSchedule(User user, long projectCode, QualityMonitorPO monitor,
                              QualityMonitorSettingPO setting) {
        validateScheduleSetting(setting);
        Date startTime = setting.getScheduleStartTime() == null
                ? new Date()
                : setting.getScheduleStartTime();
        Date endTime = setting.getScheduleEndTime() == null
                ? farFuture(startTime)
                : setting.getScheduleEndTime();
        if (!endTime.after(startTime)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "scheduleEndTime");
        }
        String timezone = defaultIfBlank(setting.getScheduleTimezone(), ZoneId.systemDefault().getId());
        ScheduleParam scheduleParam = new ScheduleParam(
                startTime, endTime, timezone, setting.getCronExpression().trim());
        String scheduleJson = JSONUtils.toJsonString(scheduleParam);
        WarningType warningType = setting.getWarningType() == null
                ? WarningType.NONE
                : setting.getWarningType();
        int warningGroupId = setting.getWarningGroupId() == null ? 0 : setting.getWarningGroupId();
        String workerGroup = defaultIfBlank(setting.getWorkerGroup(), DEFAULT_WORKER_GROUP);
        String tenantCode = defaultIfBlank(setting.getTenantCode(), DEFAULT_TENANT_CODE);
        Schedule existing = scheduleDao.queryByWorkflowDefinitionCode(monitor.getWorkflowDefinitionCode());
        if (existing != null) {
            if (existing.getReleaseState() == ReleaseState.ONLINE) {
                schedulerService.offlineSchedulerByWorkflowCode(monitor.getWorkflowDefinitionCode());
            }
            schedulerService.updateSchedule(user, projectCode, existing.getId(), scheduleJson,
                    warningType, warningGroupId, FailureStrategy.END, Priority.MEDIUM,
                    workerGroup, tenantCode, -1L);
            schedulerService.onlineScheduler(user, projectCode, existing.getId());
        } else {
            Schedule created = schedulerService.insertSchedule(user, projectCode,
                    monitor.getWorkflowDefinitionCode(), scheduleJson, warningType, warningGroupId,
                    FailureStrategy.END, Priority.MEDIUM, workerGroup, tenantCode, -1L);
            schedulerService.onlineScheduler(user, projectCode, created.getId());
        }
    }

    private WorkflowDefinition createHiddenWorkflow(User user, long projectCode, QualityMonitorPO monitor,
                                                    DataQualityTaskParamsVO snapshot,
                                                    QualityMonitorSettingPO setting) {
        TaskDefinitionLog task = newTaskDefinition(monitor, snapshot, setting, user, projectCode, null);
        WorkflowTaskRelationLog relation = newRelation(
                monitor.getTaskCode(), Constants.VERSION_FIRST, task.getName());
        return workflowDefinitionService.createWorkflowDefinition(
                user, projectCode, "data_quality_" + monitor.getTaskCode(),
                truncate(defaultString(monitor.getDescription(), ""), 255),
                "[]", "[]", 0,
                JSONUtils.toJsonString(Collections.singletonList(relation)),
                JSONUtils.toJsonString(Collections.singletonList(task)),
                "{}", WorkflowExecutionTypeEnum.SERIAL_DISCARD);
    }

    private void updateHiddenWorkflow(User user, long projectCode, QualityMonitorPO monitor,
                                      DataQualityTaskParamsVO snapshot, QualityMonitorSettingPO setting) {
        WorkflowDefinition workflow = requireWorkflow(projectCode, monitor.getWorkflowDefinitionCode());
        TaskDefinition original = taskDefinitionDao.queryByCode(monitor.getTaskCode());
        if (original == null || original.getProjectCode() != projectCode
                || !TASK_TYPE.equals(original.getTaskType()) || original.getFlag() == Flag.NO) {
            throw new ServiceException(Status.TASK_DEFINE_NOT_EXIST, monitor.getTaskCode());
        }
        TaskDefinitionLog task = newTaskDefinition(
                monitor, snapshot, setting, user, projectCode, original.getVersion());
        WorkflowTaskRelationLog relation = newRelation(
                monitor.getTaskCode(), original.getVersion(), task.getName());
        workflowDefinitionService.updateWorkflowDefinition(user, projectCode,
                workflow.getName(), workflow.getCode(),
                truncate(defaultString(monitor.getDescription(), ""), 255),
                "[]", "[]", 0,
                JSONUtils.toJsonString(Collections.singletonList(relation)),
                JSONUtils.toJsonString(Collections.singletonList(task)),
                WorkflowExecutionTypeEnum.SERIAL_DISCARD);
    }

    private TaskDefinitionLog newTaskDefinition(QualityMonitorPO monitor, DataQualityTaskParamsVO snapshot,
                                                QualityMonitorSettingPO setting, User user, long projectCode,
                                                Integer version) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(monitor.getTaskCode());
        task.setName(monitor.getMonitorName());
        task.setDescription(truncate(defaultString(monitor.getDescription(), ""), 255));
        task.setTaskType(TASK_TYPE);
        task.setTaskExecuteType(TaskExecuteType.BATCH);
        task.setTaskParams(JSONUtils.toJsonString(snapshot));
        task.setProjectCode(projectCode);
        task.setUserId(user.getId());
        task.setWorkerGroup(defaultIfBlank(setting.getWorkerGroup(), DEFAULT_WORKER_GROUP));
        task.setEnvironmentCode(-1L);
        task.setTaskPriority(Priority.MEDIUM);
        task.setTimeoutFlag(TimeoutFlag.CLOSE);
        task.setFlag(Flag.YES);
        task.setFailRetryTimes(0);
        if (version != null) {
            task.setVersion(version);
        }
        return task;
    }

    private WorkflowTaskRelationLog newRelation(long taskCode, int version, String name) {
        WorkflowTaskRelationLog relation = new WorkflowTaskRelationLog();
        relation.setPreTaskCode(0);
        relation.setPostTaskCode(taskCode);
        relation.setPostTaskVersion(version);
        relation.setName(name);
        return relation;
    }

    private void validateRequestBasics(DataQualityMonitorRequest request) {
        if (request == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "request");
        }
        String name = trimToNull(request.getMonitorName());
        if (name == null || name.length() > 100) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "monitorName");
        }
        if (request.getDescription() != null && request.getDescription().length() > 500) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "description");
        }
        if (StringUtils.isBlank(request.getDimensionTableId())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "dimensionTableId");
        }
    }

    private void requireUniqueName(long projectCode, String monitorName, Long excludeId) {
        if (qualityMonitorDao.queryByName(projectCode, monitorName, excludeId) != null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "monitorName");
        }
    }

    private PublishedQualityTableRow requirePublishedTable(long projectCode, String dimensionTableId) {
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(
                projectCode, dimensionTableId);
        if (published == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "dimensionTableId");
        }
        return published;
    }

    private DataSource requireDatasource(long projectCode, Integer datasourceId) {
        if (datasourceId == null || datasourceId <= 0) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        DataSource dataSource = dataSourceDao.queryByIdAndProjectCode(datasourceId, projectCode);
        if (dataSource == null || dataSource.getType() == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return dataSource;
    }

    private QualityMonitorPO requireMonitor(long projectCode, long monitorId) {
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCode(monitorId, projectCode);
        if (monitor == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return monitor;
    }

    private QualityMonitorPO requireMonitorForUpdate(long projectCode, long monitorId) {
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCodeForUpdate(monitorId, projectCode);
        if (monitor == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return monitor;
    }

    private QualityMonitorSettingPO requireSetting(long monitorId) {
        QualityMonitorSettingPO setting = qualityMonitorSettingDao.queryByMonitorId(monitorId);
        return setting == null ? defaultSetting() : setting;
    }

    private WorkflowDefinition requireWorkflow(long projectCode, long workflowDefinitionCode) {
        WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(workflowDefinitionCode)
                .orElseThrow(() -> new ServiceException(Status.WORKFLOW_DEFINITION_NOT_EXIST,
                        String.valueOf(workflowDefinitionCode)));
        if (workflow.getProjectCode() != projectCode) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return workflow;
    }

    private void ensureMonitorEditable(QualityMonitorPO monitor) {
        if (Boolean.TRUE.equals(monitor.getEnabled())) {
            throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, monitor.getMonitorName());
        }
        WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(monitor.getWorkflowDefinitionCode())
                .orElse(null);
        if (workflow != null && workflow.getReleaseState() == ReleaseState.ONLINE) {
            throw new ServiceException(Status.WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT, workflow.getName());
        }
    }

    private void ensureStopped(QualityMonitorPO monitor) {
        if (qualityExecutionDao.existsActiveByMonitorId(monitor.getProjectCode(), monitor.getId())
                || !workflowInstanceDao.queryByWorkflowDefinitionCodeAndStatus(
                        monitor.getWorkflowDefinitionCode(),
                        WorkflowExecutionStatus.NOT_TERMINAL_STATES).isEmpty()) {
            throw new ServiceException(Status.WORKFLOW_INSTANCE_EXIST, monitor.getWorkflowDefinitionCode());
        }
    }

    private boolean isWorkflowOffline(long workflowDefinitionCode) {
        WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(workflowDefinitionCode).orElse(null);
        return workflow == null || workflow.getReleaseState() == ReleaseState.OFFLINE;
    }

    private String validateWhereClause(long projectCode, PublishedQualityTableRow published,
                                       DataSource dataSource, String whereClause) {
        String normalized = trimToNull(whereClause);
        if (normalized == null) {
            return null;
        }
        validateWhereSyntax(dataSource, published, normalized);
        return normalized;
    }

    private void validateWhereSyntax(DataSource dataSource, PublishedQualityTableRow published,
                                     String whereClause) {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setType(dataSource.getType().name());
        parameters.setDatabase(published.getDatabaseName());
        parameters.setTable(published.getTargetTable());
        parameters.setWhereClause(whereClause);
        DataQualityParameters.Rule probe = new DataQualityParameters.Rule();
        probe.setRuleName("where validation");
        probe.setRuleType(DataQualityRuleType.TABLE_ROW_COUNT.name());
        probe.setComparisonOperator(DataQualityComparisonOperator.EQ.name());
        probe.setThreshold(java.math.BigDecimal.ZERO);
        probe.setEnabled(true);
        parameters.setRules(Collections.singletonList(probe));
        try {
            new DataQualitySqlCompiler().compile(parameters, probe);
        } catch (IllegalArgumentException exception) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, exception.getMessage());
        }
    }

    private List<QualityMonitorRulePO> validateAndBuildRules(long projectCode,
                                                             List<DataQualityMonitorRequest.Rule> requestRules,
                                                             List<DimensionTableFieldPO> fields,
                                                             PublishedQualityTableRow published, DataSource dataSource,
                                                             String whereClause) {
        if (requestRules == null || requestRules.isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "rules");
        }
        Map<String, DimensionTableFieldPO> fieldByName = new LinkedHashMap<>();
        for (DimensionTableFieldPO field : fields) {
            if (field.getFieldName() != null) {
                fieldByName.put(field.getFieldName().toLowerCase(Locale.ROOT), field);
            }
        }
        List<QualityMonitorRulePO> rules = new ArrayList<>();
        int enabledCount = 0;
        int index = 0;
        for (DataQualityMonitorRequest.Rule requestRule : requestRules) {
            if (requestRule == null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "rules");
            }
            QualityMonitorRulePO rule = buildRule(requestRule, fieldByName, index++);
            applyTemplateReference(projectCode, requestRule, rule);
            if (!Boolean.FALSE.equals(rule.getEnabled())) {
                enabledCount++;
            }
            rules.add(rule);
        }
        if (enabledCount == 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "rules");
        }
        validateRulesWithCompiler(rules, published, dataSource, whereClause);
        return rules;
    }

    private QualityMonitorRulePO buildRule(DataQualityMonitorRequest.Rule request,
                                           Map<String, DimensionTableFieldPO> fieldByName, int index) {
        DataQualityRuleType ruleType = request.getRuleType();
        if (ruleType == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "ruleType");
        }
        String ruleName = trimToNull(request.getRuleName());
        if (ruleName == null || ruleName.length() > 100) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "ruleName");
        }
        DataQualityRuleScope scope = request.getRuleScope() == null
                ? ruleType.getScope()
                : request.getRuleScope();
        if (scope != ruleType.getScope()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "ruleScope");
        }
        String columnName = null;
        if (ruleType == DataQualityRuleType.COLUMN_NOT_NULL
                || ruleType == DataQualityRuleType.COLUMN_UNIQUE
                || ruleType == DataQualityRuleType.COLUMN_RANGE
                || ruleType == DataQualityRuleType.COLUMN_ENUM) {
            columnName = resolveField(request.getColumnName(), fieldByName);
        } else if (ruleType == DataQualityRuleType.CUSTOM_SQL && StringUtils.isNotBlank(request.getColumnName())) {
            columnName = resolveField(request.getColumnName(), fieldByName);
        }
        DataQualityComparisonOperator operator = request.getComparisonOperator();
        java.math.BigDecimal threshold = request.getThreshold();
        java.math.BigDecimal thresholdEnd = request.getThresholdEnd();
        List<String> enumValues = normalizeEnumValues(request.getEnumValues());
        String customSql = trimToNull(request.getCustomSql());
        if (ruleType == DataQualityRuleType.COLUMN_RANGE) {
            if (threshold == null || thresholdEnd == null || threshold.compareTo(thresholdEnd) > 0) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "threshold");
            }
            operator = DataQualityComparisonOperator.EQ;
        } else if (ruleType == DataQualityRuleType.COLUMN_ENUM) {
            if (enumValues.isEmpty()) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "enumValues");
            }
            operator = DataQualityComparisonOperator.EQ;
        } else {
            if (threshold == null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "threshold");
            }
            if (operator == null) {
                operator = DataQualityComparisonOperator.EQ;
            }
            if (operator == DataQualityComparisonOperator.BETWEEN) {
                if (thresholdEnd == null || threshold.compareTo(thresholdEnd) > 0) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "thresholdEnd");
                }
            } else {
                thresholdEnd = null;
            }
            if (ruleType == DataQualityRuleType.CUSTOM_SQL && customSql == null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "customSql");
            }
        }
        QualityMonitorRulePO rule = new QualityMonitorRulePO();
        rule.setTemplateId(request.getTemplateId());
        rule.setTemplateCode(truncate(defaultIfBlank(request.getTemplateCode(), ruleType.name()), 64));
        rule.setRuleName(ruleName);
        rule.setRuleType(ruleType);
        rule.setRuleScope(scope);
        rule.setQualityDimension(truncate(defaultIfBlank(request.getQualityDimension(), ruleType.getDimension()), 40));
        rule.setColumnName(columnName);
        rule.setComparisonOperator(operator);
        rule.setThresholdValue(threshold);
        rule.setThresholdEnd(thresholdEnd);
        rule.setEnumValuesJson(enumValues.isEmpty() ? null : JSONUtils.toJsonString(enumValues));
        rule.setCustomSql(ruleType == DataQualityRuleType.CUSTOM_SQL ? customSql : null);
        rule.setEnabled(request.getEnabled() == null ? Boolean.TRUE : request.getEnabled());
        rule.setSortOrder(request.getSortOrder() == null ? index : request.getSortOrder());
        return rule;
    }

    private void applyTemplateReference(long projectCode, DataQualityMonitorRequest.Rule request,
                                        QualityMonitorRulePO rule) {
        if (request.getTemplateId() == null) {
            return;
        }
        if (request.getTemplateId() <= 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateId");
        }
        QualityRuleTemplatePO template = qualityRuleTemplateDao.queryByIdAndProjectCode(
                request.getTemplateId(), projectCode);
        if (template == null || !Boolean.TRUE.equals(template.getEnabled())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateId");
        }
        if (template.getRuleType() != rule.getRuleType()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateId");
        }
        if (StringUtils.isNotBlank(request.getTemplateCode())
                && !template.getTemplateCode().equalsIgnoreCase(request.getTemplateCode().trim())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateCode");
        }
        rule.setTemplateId(template.getId());
        rule.setTemplateCode(template.getTemplateCode());
        if (StringUtils.isBlank(request.getQualityDimension())
                && StringUtils.isNotBlank(template.getQualityDimension())) {
            rule.setQualityDimension(truncate(template.getQualityDimension(), 40));
        }
    }

    private String resolveField(String columnName, Map<String, DimensionTableFieldPO> fieldByName) {
        String normalized = trimToNull(columnName);
        if (normalized == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "columnName");
        }
        DimensionTableFieldPO field = fieldByName.get(normalized.toLowerCase(Locale.ROOT));
        if (field == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "columnName");
        }
        return field.getFieldName();
    }

    private List<String> normalizeEnumValues(List<String> values) {
        if (values == null) {
            return Collections.emptyList();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                result.add(value.trim());
            }
        }
        return new ArrayList<>(result);
    }

    private void validateRulesWithCompiler(List<QualityMonitorRulePO> rules,
                                           PublishedQualityTableRow published, DataSource dataSource,
                                           String whereClause) {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setType(dataSource.getType().name());
        parameters.setDatabase(published.getDatabaseName());
        parameters.setTable(published.getTargetTable());
        parameters.setWhereClause(whereClause);
        List<DataQualityParameters.Rule> pluginRules = new ArrayList<>();
        for (QualityMonitorRulePO rule : rules) {
            pluginRules.add(toPluginRule(rule));
        }
        parameters.setRules(pluginRules);
        DataQualitySqlCompiler compiler = new DataQualitySqlCompiler();
        for (DataQualityParameters.Rule pluginRule : pluginRules) {
            try {
                compiler.compile(parameters, pluginRule);
            } catch (IllegalArgumentException exception) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, exception.getMessage());
            }
        }
    }

    private QualityMonitorSettingPO validateAndBuildSettings(DataQualityMonitorRequest.Settings source) {
        DataQualityMonitorRequest.Settings settings = source == null
                ? new DataQualityMonitorRequest.Settings()
                : source;
        QualityMonitorSettingPO result = defaultSetting();
        DataQualityRunMode runMode = settings.getRunMode() == null
                ? DataQualityRunMode.MANUAL
                : settings.getRunMode();
        result.setRunMode(runMode);
        result.setCronExpression(trimToNull(settings.getCronExpression()));
        result.setScheduleStartTime(settings.getScheduleStartTime());
        result.setScheduleEndTime(settings.getScheduleEndTime());
        result.setScheduleTimezone(trimToNull(settings.getScheduleTimezone()));
        if (runMode == DataQualityRunMode.SCHEDULE) {
            validateScheduleSetting(result);
        } else {
            result.setCronExpression(null);
            result.setScheduleStartTime(null);
            result.setScheduleEndTime(null);
            result.setScheduleTimezone(null);
        }
        result.setRuleFailureAction(settings.getRuleFailureAction() == null
                ? DataQualityRuleFailureAction.CONTINUE
                : settings.getRuleFailureAction());
        WarningType warningType = settings.getWarningType() == null
                ? WarningType.NONE
                : settings.getWarningType();
        Integer warningGroupId = settings.getWarningGroupId();
        if (warningType == WarningType.NONE) {
            if (warningGroupId != null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
            }
        } else {
            if (warningGroupId == null || warningGroupId <= 0) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
            }
            validateAlertGroup(warningGroupId);
        }
        result.setWarningType(warningType);
        result.setWarningGroupId(warningType == WarningType.NONE ? null : warningGroupId);
        String workerGroup = defaultIfBlank(settings.getWorkerGroup(), DEFAULT_WORKER_GROUP);
        if (workerGroup.length() > 255) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "workerGroup");
        }
        String tenantCode = defaultIfBlank(settings.getTenantCode(), DEFAULT_TENANT_CODE);
        if (tenantCode.length() > 255) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "tenantCode");
        }
        validateTenantCode(tenantCode);
        result.setWorkerGroup(workerGroup);
        result.setTenantCode(tenantCode);
        return result;
    }

    private void validateScheduleSetting(QualityMonitorSettingPO setting) {
        if (setting.getRunMode() != DataQualityRunMode.SCHEDULE) {
            return;
        }
        String cron = trimToNull(setting.getCronExpression());
        if (cron == null || !CronUtils.isValidExpression(cron)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "cronExpression");
        }
        if (StringUtils.isNotBlank(setting.getScheduleTimezone())) {
            try {
                ZoneId.of(setting.getScheduleTimezone().trim());
            } catch (DateTimeException exception) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "scheduleTimezone");
            }
            setting.setScheduleTimezone(setting.getScheduleTimezone().trim());
        } else {
            setting.setScheduleTimezone(ZoneId.systemDefault().getId());
        }
        if (setting.getScheduleStartTime() != null && setting.getScheduleEndTime() != null
                && !setting.getScheduleEndTime().after(setting.getScheduleStartTime())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "scheduleEndTime");
        }
    }

    private void validateAlertGroup(Integer warningGroupId) {
        AlertGroup alertGroup = alertGroupDao.queryById(warningGroupId);
        if (alertGroup == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
        }
        List<io.yak.ops.dao.entity.AlertPluginInstance> channels =
                alertDao.listInstanceByAlertGroupId(warningGroupId);
        if (channels == null || channels.isEmpty()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "warningGroupId");
        }
    }

    private QualityMonitorSettingPO defaultSetting() {
        QualityMonitorSettingPO setting = new QualityMonitorSettingPO();
        setting.setRunMode(DataQualityRunMode.MANUAL);
        setting.setRuleFailureAction(DataQualityRuleFailureAction.CONTINUE);
        setting.setWarningType(WarningType.NONE);
        setting.setWorkerGroup(DEFAULT_WORKER_GROUP);
        setting.setTenantCode(DEFAULT_TENANT_CODE);
        return setting;
    }

    private void saveRules(long monitorId, List<QualityMonitorRulePO> rules, String actor, Date now) {
        for (QualityMonitorRulePO rule : rules) {
            rule.setMonitorId(monitorId);
            rule.setCreateTime(now);
            rule.setUpdateTime(now);
            qualityMonitorRuleDao.insert(rule);
        }
    }

    private void applyPublishedTarget(QualityMonitorPO monitor, PublishedQualityTableRow published,
                                      DataSource dataSource) {
        monitor.setDimensionTableId(published.getDimensionTableId());
        monitor.setPublishId(published.getPublishId());
        monitor.setDatasourceId(published.getDatasourceId());
        monitor.setDatasourceName(defaultIfBlank(dataSource.getName(), published.getDatasourceName()));
        monitor.setDatabaseName(published.getDatabaseName());
        monitor.setTableName(published.getTargetTable());
        monitor.setTableCnName(defaultIfBlank(published.getTableCnName(), published.getDimensionTableName()));
    }

    private DataQualityTaskParamsVO buildTaskParams(QualityMonitorPO monitor, List<QualityMonitorRulePO> rules,
                                                    QualityMonitorSettingPO setting, DataSource dataSource) {
        DataQualityTaskParamsVO params = new DataQualityTaskParamsVO();
        params.setMonitorId(monitor.getId());
        params.setMonitorName(monitor.getMonitorName());
        params.setDimensionTableId(monitor.getDimensionTableId());
        params.setPublishId(monitor.getPublishId());
        params.setDatasource(monitor.getDatasourceId());
        params.setDatasourceName(monitor.getDatasourceName());
        params.setType(dataSource.getType().name());
        params.setDatabase(monitor.getDatabaseName());
        params.setTable(monitor.getTableName());
        params.setTableCnName(monitor.getTableCnName());
        params.setWhereClause(monitor.getWhereClause());
        params.setOwner(monitor.getOwner());
        params.setRuleFailureAction(setting == null || setting.getRuleFailureAction() == null
                ? DataQualityRuleFailureAction.CONTINUE.name()
                : setting.getRuleFailureAction().name());
        params.setQueryTimeoutSeconds(DEFAULT_QUERY_TIMEOUT_SECONDS);
        params.setRules(toRuleVOs(rules));
        return params;
    }

    private void validateMonitorSnapshot(QualityMonitorPO monitor, List<QualityMonitorRulePO> rules,
                                         DataSource dataSource) {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setType(dataSource.getType().name());
        parameters.setDatabase(monitor.getDatabaseName());
        parameters.setTable(monitor.getTableName());
        parameters.setWhereClause(monitor.getWhereClause());
        List<DataQualityParameters.Rule> pluginRules = new ArrayList<>();
        for (QualityMonitorRulePO rule : rules) {
            pluginRules.add(toPluginRule(rule));
        }
        parameters.setRules(pluginRules);
        DataQualitySqlCompiler compiler = new DataQualitySqlCompiler();
        for (DataQualityParameters.Rule pluginRule : pluginRules) {
            try {
                compiler.compile(parameters, pluginRule);
            } catch (IllegalArgumentException exception) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, exception.getMessage());
            }
        }
    }

    private DataQualityMonitorVO detailVO(long projectCode, QualityMonitorPO monitor) {
        List<QualityMonitorRulePO> rules = qualityMonitorRuleDao.queryByMonitorId(monitor.getId());
        QualityMonitorSettingPO setting = qualityMonitorSettingDao.queryByMonitorId(monitor.getId());
        Map<String, String> latest = qualityMetadataDao.queryLatestPublishIds(
                projectCode, Collections.singletonList(monitor.getDimensionTableId()));
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(
                projectCode, monitor.getDimensionTableId());
        return toMonitorVO(monitor, setting, rules, latest.get(monitor.getDimensionTableId()),
                published == null ? null : published.getDimensionTableName(),
                qualityExecutionDao.existsActiveByMonitorId(projectCode, monitor.getId()));
    }

    private DataQualityMonitorVO toMonitorVO(QualityMonitorPO monitor, QualityMonitorSettingPO setting,
                                             List<QualityMonitorRulePO> rules, String latestPublishId,
                                             String dimensionTableName, boolean activeExecution) {
        DataQualityMonitorVO vo = new DataQualityMonitorVO();
        vo.setId(monitor.getId());
        vo.setMonitorName(monitor.getMonitorName());
        vo.setDescription(monitor.getDescription());
        vo.setDimensionTableId(monitor.getDimensionTableId());
        vo.setDimensionTableName(dimensionTableName);
        vo.setPublishId(monitor.getPublishId());
        vo.setLatestPublishId(latestPublishId);
        vo.setStale(!Objects.equals(monitor.getPublishId(), latestPublishId));
        vo.setDatasourceId(monitor.getDatasourceId());
        vo.setDatasourceName(monitor.getDatasourceName());
        vo.setDatabaseName(monitor.getDatabaseName());
        vo.setTableName(monitor.getTableName());
        vo.setTableCnName(monitor.getTableCnName());
        vo.setWhereClause(monitor.getWhereClause());
        vo.setOwner(monitor.getOwner());
        vo.setEnabled(monitor.getEnabled());
        vo.setActiveExecution(activeExecution);
        vo.setTaskCode(monitor.getTaskCode());
        vo.setWorkflowDefinitionCode(monitor.getWorkflowDefinitionCode());
        vo.setRevision(monitor.getRevision());
        vo.setLastResult(monitor.getLastResult());
        vo.setLastExecutionNo(monitor.getLastExecutionNo());
        vo.setLastRunTime(monitor.getLastRunTime());
        vo.setCreatedBy(monitor.getCreatedBy());
        vo.setUpdatedBy(monitor.getUpdatedBy());
        vo.setCreateTime(monitor.getCreateTime());
        vo.setUpdateTime(monitor.getUpdateTime());
        if (setting != null) {
            vo.setSettings(toSettingVO(setting));
        }
        if (rules != null) {
            vo.setRules(toRuleVOs(rules));
        }
        return vo;
    }

    private DataQualityMonitorSettingVO toSettingVO(QualityMonitorSettingPO setting) {
        DataQualityMonitorSettingVO vo = new DataQualityMonitorSettingVO();
        vo.setRunMode(setting.getRunMode());
        vo.setCronExpression(setting.getCronExpression());
        vo.setScheduleStartTime(setting.getScheduleStartTime());
        vo.setScheduleEndTime(setting.getScheduleEndTime());
        vo.setScheduleTimezone(setting.getScheduleTimezone());
        vo.setRuleFailureAction(setting.getRuleFailureAction());
        vo.setWarningType(setting.getWarningType());
        vo.setWarningGroupId(setting.getWarningGroupId());
        vo.setWorkerGroup(setting.getWorkerGroup());
        vo.setTenantCode(setting.getTenantCode());
        return vo;
    }

    private List<DataQualityMonitorRuleVO> toRuleVOs(List<QualityMonitorRulePO> rules) {
        List<DataQualityMonitorRuleVO> result = new ArrayList<>();
        if (rules == null) {
            return result;
        }
        for (QualityMonitorRulePO rule : rules) {
            result.add(toRuleVO(rule));
        }
        return result;
    }

    private DataQualityMonitorRuleVO toRuleVO(QualityMonitorRulePO rule) {
        DataQualityMonitorRuleVO vo = new DataQualityMonitorRuleVO();
        vo.setId(rule.getId());
        vo.setTemplateId(rule.getTemplateId());
        vo.setTemplateCode(rule.getTemplateCode());
        vo.setRuleName(rule.getRuleName());
        vo.setRuleType(rule.getRuleType());
        vo.setRuleScope(rule.getRuleScope());
        vo.setQualityDimension(rule.getQualityDimension());
        vo.setColumnName(rule.getColumnName());
        vo.setComparisonOperator(rule.getComparisonOperator());
        vo.setThreshold(rule.getThresholdValue());
        vo.setThresholdEnd(rule.getThresholdEnd());
        vo.setEnumValues(parseEnumValues(rule.getEnumValuesJson()));
        vo.setCustomSql(rule.getCustomSql());
        vo.setEnabled(rule.getEnabled());
        vo.setSortOrder(rule.getSortOrder());
        return vo;
    }

    private DataQualityParameters.Rule toPluginRule(QualityMonitorRulePO rule) {
        DataQualityParameters.Rule plugin = new DataQualityParameters.Rule();
        plugin.setRuleId(rule.getId());
        plugin.setRuleName(rule.getRuleName());
        plugin.setTemplateCode(rule.getTemplateCode());
        plugin.setRuleType(rule.getRuleType() == null ? null : rule.getRuleType().name());
        plugin.setRuleScope(rule.getRuleScope() == null ? null : rule.getRuleScope().name());
        plugin.setQualityDimension(rule.getQualityDimension());
        plugin.setColumnName(rule.getColumnName());
        plugin.setComparisonOperator(rule.getComparisonOperator() == null
                ? null
                : rule.getComparisonOperator().name());
        plugin.setThreshold(rule.getThresholdValue());
        plugin.setThresholdEnd(rule.getThresholdEnd());
        plugin.setEnumValues(parseEnumValues(rule.getEnumValuesJson()));
        plugin.setCustomSql(rule.getCustomSql());
        plugin.setEnabled(rule.getEnabled());
        plugin.setSortOrder(rule.getSortOrder());
        return plugin;
    }

    private List<String> parseEnumValues(String json) {
        if (StringUtils.isBlank(json)) {
            return Collections.emptyList();
        }
        try {
            List<String> values = JSONUtils.toList(json, String.class);
            return values == null ? Collections.emptyList() : values;
        } catch (RuntimeException ignored) {
            return Collections.emptyList();
        }
    }

    private String resolveOwner(String owner, User user) {
        String resolved = trimToNull(owner);
        if (resolved == null) {
            resolved = user.getUserName();
        }
        if (resolved == null || resolved.length() > 100) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "owner");
        }
        return resolved;
    }

    private static String actor(User user) {
        String name = user == null ? null : user.getUserName();
        return truncate(defaultIfBlank(name, "system"), 128);
    }

    private static String generateExecutionNo() {
        String random = UUID.randomUUID().toString().replace("-", "")
                .substring(0, 8).toUpperCase(Locale.ROOT);
        return "DQ" + System.currentTimeMillis() + random;
    }

    private static Date farFuture(Date start) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(start);
        calendar.add(Calendar.YEAR, 100);
        return calendar.getTime();
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return StringUtils.isBlank(value) ? fallback : value.trim();
    }

    private static String defaultString(String value, String fallback) {
        return StringUtils.isBlank(value) ? fallback : value.trim();
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String message(Throwable throwable) {
        String message = throwable == null ? null : throwable.getMessage();
        return StringUtils.isBlank(message)
                ? (throwable == null ? "unknown error" : throwable.getClass().getSimpleName())
                : message.trim();
    }

    private static final class ManualRunAdmission {

        private final QualityExecutionPO execution;
        private final long workflowDefinitionCode;
        private final WarningType warningType;
        private final Integer warningGroupId;
        private final String workerGroup;
        private final String tenantCode;

        private ManualRunAdmission(QualityExecutionPO execution, long workflowDefinitionCode,
                                   WarningType warningType, Integer warningGroupId,
                                   String workerGroup, String tenantCode) {
            this.execution = execution;
            this.workflowDefinitionCode = workflowDefinitionCode;
            this.warningType = warningType;
            this.warningGroupId = warningGroupId;
            this.workerGroup = workerGroup;
            this.tenantCode = tenantCode;
        }
    }
}
