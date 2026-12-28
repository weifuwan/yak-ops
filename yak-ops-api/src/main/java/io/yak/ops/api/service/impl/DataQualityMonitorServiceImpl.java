package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.dto.workflow.WorkflowTriggerRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityMonitorService;
import io.yak.ops.api.service.ExecutorService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.service.WorkflowDefinitionService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.api.vo.DataQualityRuleVO;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.enums.CommandType;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.FailureStrategy;
import io.yak.ops.common.enums.Flag;
import io.yak.ops.common.enums.Priority;
import io.yak.ops.common.enums.ReleaseState;
import io.yak.ops.common.enums.TaskDependType;
import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.common.enums.TimeoutFlag;
import io.yak.ops.common.enums.WarningType;
import io.yak.ops.common.enums.WorkflowExecutionTypeEnum;
import io.yak.ops.common.utils.CodeGenerateUtils;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.AlertDao;
import io.yak.ops.dao.entity.AlertGroup;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorCompareDatasetPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.TaskDefinitionLog;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.entity.WorkflowDefinition;
import io.yak.ops.dao.entity.WorkflowTaskRelationLog;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.AlertGroupDao;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.WorkflowDefinitionDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.dao.repository.quality.QualityMonitorCompareDatasetDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;
import io.yak.ops.dao.repository.quality.QualityMonitorTagDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;
import io.yak.ops.plugin.task.dataquality.DataQualityParameters;
import io.yak.ops.service.dataquality.DataQualityMonitorExecutionService;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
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
    private static final List<String> ALL_POLICY_COMBOS = Arrays.asList(
            "STRONG:RED", "STRONG:ORANGE", "STRONG:CHECK_FAILED",
            "WEAK:RED", "WEAK:ORANGE", "WEAK:CHECK_FAILED");

    private final ProjectService projectService;
    private final QualityMetadataDao qualityMetadataDao;
    private final DataSourceDao dataSourceDao;
    private final QualityRuleDao qualityRuleDao;
    private final QualityMonitorDao qualityMonitorDao;
    private final QualityMonitorRuleDao qualityMonitorRuleDao;
    private final QualityMonitorCompareDatasetDao qualityMonitorCompareDatasetDao;
    private final QualityMonitorTagDao qualityMonitorTagDao;
    private final QualityTagDao qualityTagDao;
    private final QualityExecutionDao qualityExecutionDao;
    private final AlertDao alertDao;
    private final AlertGroupDao alertGroupDao;
    private final WorkflowDefinitionDao workflowDefinitionDao;
    private final WorkflowDefinitionService workflowDefinitionService;
    private final ExecutorService executorService;
    private final DataQualityRuleSupport ruleSupport;
    private final DataQualityMonitorExecutionService monitorExecutionService;
    private final PlatformTransactionManager transactionManager;

    @Override
    public PageInfo<DataQualityMonitorVO> listMonitors(User user, long projectCode, int pageNo, int pageSize,
                                                       String keyword, String tableKeyword, Integer datasourceId,
                                                       String owner, String dimensionTableId, Long tagId) {
        authorizeRead(user, projectCode);
        IPage<QualityMonitorPO> page = qualityMonitorDao.queryMonitorPage(
                new Page<QualityMonitorPO>(pageNo, pageSize), projectCode,
                like(keyword), like(tableKeyword), datasourceId,
                StringUtils.trimToNull(owner), StringUtils.trimToNull(dimensionTableId), tagId);
        Map<String, PublishedQualityTableRow> tables = loadTables(projectCode, page.getRecords());
        List<Long> monitorIds = new ArrayList<>();
        for (QualityMonitorPO monitor : page.getRecords()) {
            monitorIds.add(monitor.getId());
        }
        Map<Long, List<QualityMonitorRulePO>> relations = loadRelations(monitorIds);
        Map<Long, QualityRulePO> ruleMap = loadRulesByIds(projectCode, relations);
        Map<Long, List<DataQualityTagVO>> tagMap = loadTagMap(projectCode, monitorIds);
        List<DataQualityMonitorVO> rows = new ArrayList<>(page.getRecords().size());
        for (QualityMonitorPO monitor : page.getRecords()) {
            rows.add(toMonitorVO(monitor, tables.get(monitor.getDimensionTableId()),
                    relations.getOrDefault(monitor.getId(), Collections.emptyList()), ruleMap,
                    tagMap.getOrDefault(monitor.getId(), new ArrayList<>()), Collections.emptyList(), false));
        }
        PageInfo<DataQualityMonitorVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataQualityMonitorVO getMonitor(User user, long projectCode, long id) {
        authorizeRead(user, projectCode);
        QualityMonitorPO monitor = requireMonitor(projectCode, id);
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(
                projectCode, monitor.getDimensionTableId());
        List<QualityMonitorRulePO> relations = qualityMonitorRuleDao.queryByMonitorId(id);
        Map<Long, QualityRulePO> ruleMap = loadRulesByIds(projectCode, Collections.singletonMap(id, relations));
        List<DataQualityTagVO> tags = loadTagMap(projectCode, Collections.singletonList(id))
                .getOrDefault(id, new ArrayList<>());
        List<QualityMonitorCompareDatasetPO> compareDatasets =
                qualityMonitorCompareDatasetDao.queryByMonitorId(projectCode, id);
        return toMonitorVO(monitor, published, relations, ruleMap, tags, compareDatasets, true);
    }

    @Override
    public DataQualityMonitorVO createMonitor(User user, long projectCode, DataQualityMonitorRequest request) {
        authorizeWrite(user, projectCode);
        ValidatedMonitor validated = validateMonitorRequest(projectCode, request, null, user);
        Date now = new Date();
        String actor = actor(user);
        QualityMonitorPO monitor = new QualityMonitorPO();
        monitor.setProjectCode(projectCode);
        monitor.setMonitorName(validated.monitorName);
        monitor.setDescription(validated.description);
        monitor.setDimensionTableId(validated.published.getDimensionTableId());
        monitor.setWhereClause(validated.whereClause);
        monitor.setOwnerName(validated.ownerName);
        monitor.setBlockEnforcementEnabled(validated.blockEnforcementEnabled);
        monitor.setBlockPolicyJson(JSONUtils.toJsonString(validated.blockPolicy));
        monitor.setAlertPolicyJson(JSONUtils.toJsonString(validated.alertPolicy));
        monitor.setAlertGroupId(validated.alertGroupId);
        monitor.setWorkerGroup(validated.workerGroup);
        monitor.setTenantCode(validated.tenantCode);
        monitor.setTaskCode(CodeGenerateUtils.genCode());
        monitor.setWorkflowDefinitionCode(0L);
        monitor.setRevision(1);
        monitor.setLastCheckResult(DataQualityCheckResult.NOT_RUN);
        monitor.setCreatedBy(actor);
        monitor.setUpdatedBy(actor);
        monitor.setCreateTime(now);
        monitor.setUpdateTime(now);

        List<Long> createdRuleIds = new ArrayList<>();
        QualityMonitorPO created = new TransactionTemplate(transactionManager).execute(status -> {
            qualityMonitorDao.insert(monitor);
            List<Long> ruleIds = new ArrayList<>(validated.existingRuleIds);
            for (QualityRulePO newRule : validated.newRules) {
                newRule.setProjectCode(projectCode);
                newRule.setCreatedBy(actor);
                newRule.setUpdatedBy(actor);
                newRule.setCreateTime(now);
                newRule.setUpdateTime(now);
                qualityRuleDao.insert(newRule);
                createdRuleIds.add(newRule.getId());
                ruleIds.add(newRule.getId());
            }
            for (Long ruleId : ruleIds) {
                QualityMonitorRulePO relation = new QualityMonitorRulePO();
                relation.setProjectCode(projectCode);
                relation.setMonitorId(monitor.getId());
                relation.setRuleId(ruleId);
                relation.setCreateTime(now);
                qualityMonitorRuleDao.insert(relation);
            }
            for (DataQualityParameters.CompareDataset compareDataset : validated.compareDatasets) {
                qualityMonitorCompareDatasetDao.insert(compareDatasetPO(monitor.getId(), projectCode,
                        compareDataset, actor, now));
            }
            List<QualityRulePO> allRules = new ArrayList<>(validated.existingRules);
            allRules.addAll(validated.newRules);
            String snapshot = ruleSupport.buildSkeletonSnapshot(
                    monitor, validated.published, validated.dataSource, allRules,
                    validated.compareDatasets);
            WorkflowDefinition workflow = createHiddenWorkflow(user, projectCode, monitor, snapshot);
            monitor.setWorkflowDefinitionCode(workflow.getCode());
            monitor.setUpdatedBy(actor);
            monitor.setUpdateTime(new Date());
            if (!qualityMonitorDao.updateById(monitor)) {
                throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
            }
            return monitor;
        });
        if (created == null) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        try {
            workflowDefinitionService.onlineWorkflowDefinition(
                    user, projectCode, created.getWorkflowDefinitionCode());
        } catch (RuntimeException exception) {
            cleanupCreatedMonitor(user, projectCode, created, createdRuleIds, exception);
            throw exception;
        }
        return getMonitor(user, projectCode, created.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityMonitorVO updateMonitor(User user, long projectCode, long id,
                                              DataQualityMonitorRequest request) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCodeForUpdate(id, projectCode);
        if (monitor == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (request == null || request.getExpectedRevision() == null
                || !Objects.equals(request.getExpectedRevision(), monitor.getRevision())) {
            throw badRequest("监控配置已被修改，请刷新后重试");
        }
        if (StringUtils.isNotBlank(request.getDimensionTableId())
                && !monitor.getDimensionTableId().equals(request.getDimensionTableId().trim())) {
            throw badRequest("监控目标模型创建后不可修改");
        }
        request.setDimensionTableId(monitor.getDimensionTableId());
        ValidatedMonitor validated = validateMonitorRequest(projectCode, request, id, user);
        Date now = new Date();
        String actor = actor(user);
        List<Long> ruleIds = new ArrayList<>(validated.existingRuleIds);
        for (QualityRulePO newRule : validated.newRules) {
            newRule.setProjectCode(projectCode);
            newRule.setCreatedBy(actor);
            newRule.setUpdatedBy(actor);
            newRule.setCreateTime(now);
            newRule.setUpdateTime(now);
            qualityRuleDao.insert(newRule);
            ruleIds.add(newRule.getId());
        }
        monitor.setMonitorName(validated.monitorName);
        monitor.setDescription(validated.description);
        monitor.setWhereClause(validated.whereClause);
        monitor.setOwnerName(validated.ownerName);
        monitor.setBlockEnforcementEnabled(validated.blockEnforcementEnabled);
        monitor.setBlockPolicyJson(JSONUtils.toJsonString(validated.blockPolicy));
        monitor.setAlertPolicyJson(JSONUtils.toJsonString(validated.alertPolicy));
        monitor.setAlertGroupId(validated.alertGroupId);
        monitor.setWorkerGroup(validated.workerGroup);
        monitor.setTenantCode(validated.tenantCode);
        monitor.setRevision(monitor.getRevision() + 1);
        monitor.setUpdatedBy(actor);
        monitor.setUpdateTime(now);
        if (!qualityMonitorDao.updateById(monitor)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        qualityMonitorRuleDao.deleteByMonitorId(id);
        for (Long ruleId : ruleIds) {
            QualityMonitorRulePO relation = new QualityMonitorRulePO();
            relation.setProjectCode(projectCode);
            relation.setMonitorId(id);
            relation.setRuleId(ruleId);
            relation.setCreateTime(now);
            qualityMonitorRuleDao.insert(relation);
        }
        qualityMonitorCompareDatasetDao.deleteByMonitorId(projectCode, id);
        for (DataQualityParameters.CompareDataset compareDataset : validated.compareDatasets) {
            qualityMonitorCompareDatasetDao.insert(compareDatasetPO(id, projectCode,
                    compareDataset, actor, now));
        }
        return getMonitor(user, projectCode, id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void attachGeneratedRule(User user, long projectCode, long monitorId, long ruleId) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCodeForUpdate(monitorId, projectCode);
        QualityRulePO rule = qualityRuleDao.queryByIdAndProjectCode(ruleId, projectCode);
        if (monitor == null || rule == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (!monitor.getDimensionTableId().equals(rule.getDimensionTableId())) {
            throw badRequest("只能关联当前模型下的规则");
        }
        PublishedQualityTableRow published = requirePublishedTable(projectCode, monitor.getDimensionTableId());
        DataSource dataSource = requireDataSource(projectCode, published.getDatasourceId());
        List<DataQualityMonitorRequest.CompareDataset> requested = new ArrayList<>();
        for (QualityMonitorCompareDatasetPO dataset : qualityMonitorCompareDatasetDao
                .queryByMonitorId(projectCode, monitorId)) {
            DataQualityMonitorRequest.CompareDataset item = new DataQualityMonitorRequest.CompareDataset();
            item.setCompareName(dataset.getCompareName());
            item.setDimensionTableId(dataset.getDimensionTableId());
            item.setFilterCondition(dataset.getFilterCondition());
            requested.add(item);
        }
        List<DataQualityParameters.CompareDataset> datasets =
                validateCompareDatasets(projectCode, published, dataSource, requested);
        List<QualityRulePO> rules = Collections.singletonList(rule);
        validateCompareReferences(rules, datasets);
        ruleSupport.validateMonitorRules(rules, published, dataSource, monitor.getWhereClause(), datasets);

        Date now = new Date();
        QualityMonitorRulePO relation = new QualityMonitorRulePO();
        relation.setProjectCode(projectCode);
        relation.setMonitorId(monitorId);
        relation.setRuleId(ruleId);
        relation.setCreateTime(now);
        qualityMonitorRuleDao.insert(relation);
        monitor.setRevision(monitor.getRevision() + 1);
        monitor.setUpdatedBy(actor(user));
        monitor.setUpdateTime(now);
        if (!qualityMonitorDao.updateById(monitor)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
    }

    @Override
    public void deleteMonitor(User user, long projectCode, long id) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCode(id, projectCode);
        if (monitor == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (qualityExecutionDao.existsActiveByMonitorId(projectCode, id)) {
            throw badRequest("该监控存在运行中的执行记录，无法删除");
        }
        WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(monitor.getWorkflowDefinitionCode())
                .orElse(null);
        if (workflow != null) {
            if (workflow.getProjectCode() != projectCode) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            if (workflow.getReleaseState() == ReleaseState.ONLINE) {
                workflowDefinitionService.offlineWorkflowDefinition(
                        user, projectCode, monitor.getWorkflowDefinitionCode());
            }
        }
        new TransactionTemplate(transactionManager).execute(status -> {
            if (workflow != null) {
                workflowDefinitionService.deleteWorkflowDefinitionByCode(
                        user, monitor.getWorkflowDefinitionCode());
            }
            qualityMonitorRuleDao.deleteByMonitorId(id);
            qualityMonitorCompareDatasetDao.deleteByMonitorId(projectCode, id);
            qualityMonitorTagDao.deleteByMonitorId(projectCode, id);
            if (!qualityMonitorDao.deleteById(id)) {
                throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
            }
            return null;
        });
    }

    @Override
    public DataQualityExecutionVO runMonitor(User user, long projectCode, long id, java.time.LocalDate businessDate) {
        authorizeWrite(user, projectCode);
        QualityMonitorPO monitor = requireMonitor(projectCode, id);
        QualityExecutionPO execution;
        try {
            execution = monitorExecutionService.prepareManualExecution(
                    projectCode, id, actor(user), businessDate);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            throw badRequest(exception.getMessage());
        }
        Map<String, String> startParams = new HashMap<>();
        startParams.put(QUALITY_EXECUTION_NO, execution.getExecutionNo());
        Integer workflowInstanceId;
        try {
            WorkflowTriggerRequest triggerRequest = WorkflowTriggerRequest.builder()
                    .loginUser(user)
                    .projectCode(projectCode)
                    .workflowDefinitionCode(monitor.getWorkflowDefinitionCode())
                    .failureStrategy(FailureStrategy.END)
                    .taskDependType(TaskDependType.TASK_POST)
                    .execType(CommandType.START_PROCESS)
                    .warningType(WarningType.NONE)
                    .warningGroupId(0)
                    .workflowInstancePriority(Priority.MEDIUM)
                    .workerGroup(StringUtils.defaultIfBlank(monitor.getWorkerGroup(), DEFAULT_WORKER_GROUP))
                    .tenantCode(StringUtils.defaultIfBlank(monitor.getTenantCode(), DEFAULT_TENANT_CODE))
                    .environmentCode(-1L)
                    .startParamList(JSONUtils.toJsonString(startParams))
                    .dryRun(Flag.NO)
                    .build();
            workflowInstanceId = executorService.triggerWorkflowDefinition(triggerRequest);
            if (workflowInstanceId == null || workflowInstanceId <= 0) {
                throw new IllegalStateException("Quality workflow trigger returned no instance id");
            }
        } catch (RuntimeException exception) {
            String message = message(exception);
            monitorExecutionService.markTriggerFailed(execution.getId(), projectCode, message);
            log.warn("Manual DATA_QUALITY run failed to trigger workflow, executionNo={}, monitorId={}",
                    execution.getExecutionNo(), id, exception);
            if (exception instanceof ServiceException) {
                throw exception;
            }
            throw new ServiceException("Failed to trigger quality workflow", exception);
        }
        monitorExecutionService.markWorkflowInstance(execution.getId(), projectCode, workflowInstanceId);
        QualityExecutionPO refreshed = qualityExecutionDao.queryByIdAndProjectCode(execution.getId(), projectCode);
        return DataQualityExecutionServiceImpl.toExecutionVO(refreshed == null ? execution : refreshed);
    }

    private ValidatedMonitor validateMonitorRequest(long projectCode, DataQualityMonitorRequest request,
                                                    Long excludeId, User user) {
        if (request == null) {
            throw badRequest("监控参数不能为空");
        }
        String monitorName = StringUtils.trimToNull(request.getMonitorName());
        if (monitorName == null || monitorName.length() > 100) {
            throw badRequest("监控名称不能为空且不能超过 100 个字符");
        }
        if (qualityMonitorDao.queryByName(projectCode, monitorName, excludeId) != null) {
            throw badRequest("当前项目已存在同名监控");
        }
        String description = StringUtils.trimToNull(request.getDescription());
        if (description != null && description.length() > 500) {
            throw badRequest("监控描述不能超过 500 个字符");
        }
        if (StringUtils.isBlank(request.getDimensionTableId())) {
            throw badRequest("请选择已发布的模型");
        }
        PublishedQualityTableRow published = requirePublishedTable(projectCode, request.getDimensionTableId().trim());
        DataSource dataSource = requireDataSource(projectCode, published.getDatasourceId());
        String whereClause = StringUtils.trimToNull(request.getWhereClause());
        ruleSupport.validateWhereClause(published, dataSource, whereClause);
        List<DataQualityParameters.CompareDataset> compareDatasets =
                validateCompareDatasets(projectCode, published, dataSource, request.getCompareDatasets());
        String ownerName = StringUtils.trimToNull(request.getOwner());
        ownerName = ownerName == null ? actor(user) : ownerName;
        if (ownerName.length() > 128) {
            throw badRequest("监控责任人不能超过 128 个字符");
        }
        Boolean blockEnforcementEnabled = Boolean.TRUE.equals(request.getBlockEnforcementEnabled());
        List<String> blockPolicy = normalizePolicy(request.getBlockPolicy(), Collections.singletonList("STRONG:RED"));
        List<String> alertPolicy = normalizePolicy(request.getAlertPolicy(), ALL_POLICY_COMBOS);
        Integer alertGroupId = request.getAlertGroupId();
        if (alertGroupId != null) {
            if (alertGroupId <= 0) {
                throw badRequest("通知组无效");
            }
            AlertGroup alertGroup = alertGroupDao.queryById(alertGroupId);
            if (alertGroup == null || alertDao.listInstanceByAlertGroupId(alertGroupId).isEmpty()) {
                throw badRequest("通知组不存在或未配置通知渠道");
            }
        }
        String workerGroup = StringUtils.defaultIfBlank(StringUtils.trimToNull(request.getWorkerGroup()),
                DEFAULT_WORKER_GROUP);
        if (workerGroup.length() > 255) {
            throw badRequest("Worker 分组不能超过 255 个字符");
        }
        String tenantCode = StringUtils.defaultIfBlank(StringUtils.trimToNull(request.getTenantCode()),
                DEFAULT_TENANT_CODE);
        if (tenantCode.length() > 255) {
            throw badRequest("租户编码不能超过 255 个字符");
        }
        Map<String, DimensionTableFieldPO> fields = loadFields(projectCode, published.getDimensionTableId());
        List<QualityRulePO> existingRules = new ArrayList<>();
        List<Long> existingRuleIds = new ArrayList<>();
        if (request.getRuleIds() != null) {
            Set<Long> ids = new LinkedHashSet<>();
            for (Long ruleId : request.getRuleIds()) {
                if (ruleId == null || ruleId <= 0) {
                    throw badRequest("规则 ID 无效");
                }
                if (!ids.add(ruleId)) {
                    throw badRequest("规则不能重复关联到同一监控");
                }
            }
            List<QualityRulePO> loaded = qualityRuleDao.queryByIdsAndProjectCode(ids, projectCode);
            if (loaded.size() != ids.size()) {
                throw badRequest("部分规则不存在或不属于当前项目");
            }
            Map<Long, QualityRulePO> loadedMap = new HashMap<>();
            for (QualityRulePO rule : loaded) {
                loadedMap.put(rule.getId(), rule);
            }
            for (Long ruleId : ids) {
                QualityRulePO rule = loadedMap.get(ruleId);
                if (!published.getDimensionTableId().equals(rule.getDimensionTableId())) {
                    throw badRequest("只能关联当前模型下的规则");
                }
                existingRules.add(rule);
                existingRuleIds.add(ruleId);
            }
        }
        List<QualityRulePO> newRules = new ArrayList<>();
        Set<String> existingNames = new HashSet<>();
        for (QualityRulePO rule : qualityRuleDao.queryByDimensionTableId(
                projectCode, published.getDimensionTableId())) {
            existingNames.add(rule.getRuleName());
        }
        if (request.getNewRules() != null) {
            for (DataQualityRuleRequest newRuleRequest : request.getNewRules()) {
                QualityRulePO newRule = ruleSupport.validateAndBuildRule(newRuleRequest, published, fields,
                        dataSource, null, published.getTableOwner(), actor(user));
                if (!existingNames.add(newRule.getRuleName())) {
                    throw badRequest("当前模型下已存在同名规则：" + newRule.getRuleName());
                }
                newRules.add(newRule);
            }
        }
        if (existingRules.isEmpty() && newRules.isEmpty()) {
            throw badRequest("质量监控至少需要关联一条规则");
        }
        List<QualityRulePO> allRules = new ArrayList<>(existingRules);
        allRules.addAll(newRules);
        validateCompareReferences(allRules, compareDatasets);
        ruleSupport.validateMonitorRules(allRules, published, dataSource, whereClause, compareDatasets);
        ValidatedMonitor validated = new ValidatedMonitor();
        validated.monitorName = monitorName;
        validated.description = description;
        validated.published = published;
        validated.dataSource = dataSource;
        validated.whereClause = whereClause;
        validated.ownerName = ownerName;
        validated.blockEnforcementEnabled = blockEnforcementEnabled;
        validated.blockPolicy = blockPolicy;
        validated.alertPolicy = alertPolicy;
        validated.alertGroupId = alertGroupId;
        validated.workerGroup = workerGroup;
        validated.tenantCode = tenantCode;
        validated.existingRules = existingRules;
        validated.existingRuleIds = existingRuleIds;
        validated.newRules = newRules;
        validated.compareDatasets = compareDatasets;
        return validated;
    }

    private List<DataQualityParameters.CompareDataset> validateCompareDatasets(
            long projectCode, PublishedQualityTableRow published, DataSource dataSource,
            List<DataQualityMonitorRequest.CompareDataset> requested) {
        List<DataQualityParameters.CompareDataset> result = new ArrayList<>();
        if (requested == null || requested.isEmpty()) {
            return result;
        }
        Set<String> names = new HashSet<>();
        for (DataQualityMonitorRequest.CompareDataset item : requested) {
            if (item == null) {
                throw badRequest("对比数据集参数不能为空");
            }
            String compareName = StringUtils.trimToNull(item.getCompareName());
            if (compareName == null || compareName.length() > 100) {
                throw badRequest("对比数据集名称不能为空且不能超过 100 个字符");
            }
            if (!names.add(compareName.toLowerCase(Locale.ROOT))) {
                throw badRequest("对比数据集名称不能重复：" + compareName);
            }
            String dimensionTableId = StringUtils.trimToNull(item.getDimensionTableId());
            if (dimensionTableId == null) {
                throw badRequest("请选择对比数据集模型");
            }
            PublishedQualityTableRow comparePublished = qualityMetadataDao.queryPublishedTable(
                    projectCode, dimensionTableId);
            if (comparePublished == null) {
                throw badRequest("对比数据集模型不存在或尚未成功发布：" + dimensionTableId);
            }
            if (!Objects.equals(comparePublished.getDatasourceId(), published.getDatasourceId())) {
                throw badRequest("对比数据集模型必须与目标模型位于同一数据源：" + compareName);
            }
            String filterCondition = StringUtils.trimToNull(item.getFilterCondition());
            ruleSupport.validateWhereClause(comparePublished, dataSource, filterCondition);
            DataQualityParameters.CompareDataset dataset = new DataQualityParameters.CompareDataset();
            dataset.setCompareName(compareName);
            dataset.setDimensionTableId(comparePublished.getDimensionTableId());
            dataset.setPublishId(comparePublished.getPublishId());
            dataset.setDatabase(comparePublished.getDatabaseName());
            dataset.setTable(comparePublished.getTargetTable());
            dataset.setFilterCondition(filterCondition);
            result.add(dataset);
        }
        return result;
    }

    private void validateCompareReferences(List<QualityRulePO> rules,
                                           List<DataQualityParameters.CompareDataset> compareDatasets) {
        Set<String> names = new HashSet<>();
        for (DataQualityParameters.CompareDataset dataset : compareDatasets) {
            names.add(dataset.getCompareName().toLowerCase(Locale.ROOT));
        }
        for (QualityRulePO rule : rules) {
            if (!"TABLE_ROW_COUNT_COMPARE_DIFF".equals(rule.getTemplateCode())
                    && !"TABLE_ROW_COUNT_COMPARE_RATIO".equals(rule.getTemplateCode())) {
                continue;
            }
            Object compareName = ruleSupport.parseParams(rule.getParamsJson()).get("compareDatasetName");
            String normalized = compareName == null ? null : StringUtils.trimToNull(compareName.toString());
            if (normalized == null || !names.contains(normalized.toLowerCase(Locale.ROOT))) {
                throw badRequest("规则「" + rule.getRuleName() + "」引用的对比数据集不存在或未配置："
                        + (normalized == null ? "" : normalized));
            }
        }
    }

    private static QualityMonitorCompareDatasetPO compareDatasetPO(long monitorId, long projectCode,
                                                                   DataQualityParameters.CompareDataset dataset,
                                                                   String actor, Date now) {
        QualityMonitorCompareDatasetPO po = new QualityMonitorCompareDatasetPO();
        po.setProjectCode(projectCode);
        po.setMonitorId(monitorId);
        po.setCompareName(dataset.getCompareName());
        po.setDimensionTableId(dataset.getDimensionTableId());
        po.setFilterCondition(dataset.getFilterCondition());
        po.setCreatedBy(actor);
        po.setUpdatedBy(actor);
        po.setCreateTime(now);
        po.setUpdateTime(now);
        return po;
    }

    private List<String> normalizePolicy(List<String> requested, List<String> defaults) {
        if (requested == null) {
            return new ArrayList<>(defaults);
        }
        Set<String> allowed = new HashSet<>(ALL_POLICY_COMBOS);
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : requested) {
            String combo = StringUtils.trimToNull(item);
            if (combo == null) {
                continue;
            }
            combo = combo.toUpperCase(Locale.ROOT);
            if (!allowed.contains(combo)) {
                throw badRequest("不支持的问题处置策略：" + item);
            }
            normalized.add(combo);
        }
        return new ArrayList<>(normalized);
    }

    private WorkflowDefinition createHiddenWorkflow(User user, long projectCode, QualityMonitorPO monitor,
                                                    String snapshot) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(monitor.getTaskCode());
        task.setName(monitor.getMonitorName());
        task.setDescription(truncate(StringUtils.defaultString(monitor.getDescription(), ""), 255));
        task.setTaskType(TASK_TYPE);
        task.setTaskExecuteType(TaskExecuteType.BATCH);
        task.setTaskParams(snapshot);
        task.setProjectCode(projectCode);
        task.setUserId(user.getId());
        task.setWorkerGroup(StringUtils.defaultIfBlank(monitor.getWorkerGroup(), DEFAULT_WORKER_GROUP));
        task.setEnvironmentCode(-1L);
        task.setTaskPriority(Priority.MEDIUM);
        task.setTimeoutFlag(TimeoutFlag.CLOSE);
        task.setFlag(Flag.YES);
        task.setFailRetryTimes(0);
        WorkflowTaskRelationLog relation = new WorkflowTaskRelationLog();
        relation.setPreTaskCode(0);
        relation.setPostTaskCode(monitor.getTaskCode());
        relation.setPostTaskVersion(Constants.VERSION_FIRST);
        relation.setName(task.getName());
        return workflowDefinitionService.createWorkflowDefinition(
                user, projectCode, "data_quality_" + monitor.getTaskCode(),
                truncate(StringUtils.defaultString(monitor.getDescription(), ""), 255),
                "[]", "[]", 0,
                JSONUtils.toJsonString(Collections.singletonList(relation)),
                JSONUtils.toJsonString(Collections.singletonList(task)),
                "{}", WorkflowExecutionTypeEnum.SERIAL_DISCARD);
    }

    private void cleanupCreatedMonitor(User user, long projectCode, QualityMonitorPO monitor,
                                       List<Long> createdRuleIds, RuntimeException original) {
        try {
            WorkflowDefinition workflow = workflowDefinitionDao.queryByCode(
                    monitor.getWorkflowDefinitionCode()).orElse(null);
            if (workflow != null) {
                if (workflow.getReleaseState() == ReleaseState.ONLINE) {
                    workflowDefinitionService.offlineWorkflowDefinition(
                            user, projectCode, monitor.getWorkflowDefinitionCode());
                }
                workflowDefinitionService.deleteWorkflowDefinitionByCode(
                        user, monitor.getWorkflowDefinitionCode());
            }
        } catch (RuntimeException exception) {
            original.addSuppressed(exception);
            log.warn("Could not clean up hidden quality workflow, monitorId={}", monitor.getId(), exception);
        }
        try {
            new TransactionTemplate(transactionManager).execute(status -> {
                qualityMonitorRuleDao.deleteByMonitorId(monitor.getId());
                qualityMonitorCompareDatasetDao.deleteByMonitorId(projectCode, monitor.getId());
                qualityMonitorTagDao.deleteByMonitorId(projectCode, monitor.getId());
                qualityMonitorDao.deleteById(monitor.getId());
                for (Long ruleId : createdRuleIds) {
                    qualityRuleDao.deleteById(ruleId);
                }
                return null;
            });
        } catch (RuntimeException exception) {
            original.addSuppressed(exception);
            log.warn("Could not clean up quality monitor after online failure, monitorId={}",
                    monitor.getId(), exception);
        }
    }

    private DataQualityMonitorVO toMonitorVO(QualityMonitorPO monitor, PublishedQualityTableRow published,
                                             List<QualityMonitorRulePO> relations,
                                             Map<Long, QualityRulePO> ruleMap,
                                             List<DataQualityTagVO> tags,
                                             List<QualityMonitorCompareDatasetPO> compareDatasets,
                                             boolean includeRules) {
        DataQualityMonitorVO vo = new DataQualityMonitorVO();
        vo.setId(monitor.getId());
        vo.setMonitorName(monitor.getMonitorName());
        vo.setDescription(monitor.getDescription());
        vo.setDimensionTableId(monitor.getDimensionTableId());
        if (published != null) {
            vo.setDimensionTableName(published.getDimensionTableName());
            vo.setTableCnName(published.getTableCnName());
            vo.setDatasourceId(published.getDatasourceId());
            vo.setDatasourceName(published.getDatasourceName());
            vo.setDatabaseName(published.getDatabaseName());
            vo.setTableName(published.getTargetTable());
            vo.setTableOwner(published.getTableOwner());
        }
        vo.setWhereClause(monitor.getWhereClause());
        vo.setOwnerName(monitor.getOwnerName());
        vo.setBlockEnforcementEnabled(Boolean.TRUE.equals(monitor.getBlockEnforcementEnabled()));
        vo.setBlockPolicy(ruleSupport.parseStringList(monitor.getBlockPolicyJson()));
        vo.setAlertPolicy(ruleSupport.parseStringList(monitor.getAlertPolicyJson()));
        vo.setAlertGroupId(monitor.getAlertGroupId());
        vo.setWorkerGroup(monitor.getWorkerGroup());
        vo.setTenantCode(monitor.getTenantCode());
        vo.setTaskCode(monitor.getTaskCode());
        vo.setWorkflowDefinitionCode(monitor.getWorkflowDefinitionCode());
        vo.setRevision(monitor.getRevision());
        vo.setLastCheckResult(monitor.getLastCheckResult());
        vo.setLastTriggerType(monitor.getLastTriggerType());
        vo.setLastExecutionNo(monitor.getLastExecutionNo());
        vo.setLastRunTime(monitor.getLastRunTime());
        vo.setCreateTime(monitor.getCreateTime());
        vo.setUpdateTime(monitor.getUpdateTime());
        vo.setTags(tags == null ? new ArrayList<>() : tags);
        List<DataQualityMonitorVO.CompareDatasetVO> compareDatasetVOs = new ArrayList<>();
        for (QualityMonitorCompareDatasetPO compareDataset : compareDatasets == null
                ? Collections.<QualityMonitorCompareDatasetPO>emptyList() : compareDatasets) {
            DataQualityMonitorVO.CompareDatasetVO compareDatasetVO = new DataQualityMonitorVO.CompareDatasetVO();
            compareDatasetVO.setCompareName(compareDataset.getCompareName());
            compareDatasetVO.setDimensionTableId(compareDataset.getDimensionTableId());
            compareDatasetVO.setFilterCondition(compareDataset.getFilterCondition());
            compareDatasetVOs.add(compareDatasetVO);
        }
        vo.setCompareDatasets(compareDatasetVOs);
        int total = 0;
        int enabled = 0;
        List<DataQualityRuleVO> rules = new ArrayList<>();
        for (QualityMonitorRulePO relation : relations) {
            QualityRulePO rule = ruleMap.get(relation.getRuleId());
            if (rule == null) {
                continue;
            }
            total++;
            if (!Boolean.FALSE.equals(rule.getEnabled())) {
                enabled++;
            }
            if (includeRules) {
                rules.add(ruleSupport.toRuleVO(rule, published));
            }
        }
        vo.setRuleCount(total);
        vo.setEnabledRuleCount(enabled);
        if (includeRules) {
            vo.setRules(rules);
        }
        return vo;
    }

    private Map<Long, List<DataQualityTagVO>> loadTagMap(long projectCode, List<Long> monitorIds) {
        Map<Long, List<DataQualityTagVO>> result = new LinkedHashMap<>();
        if (monitorIds == null || monitorIds.isEmpty()) {
            return result;
        }
        Map<Long, QualityTagPO> tagsById = new LinkedHashMap<>();
        for (QualityTagPO tag : qualityTagDao.queryByProjectCode(projectCode)) {
            tagsById.put(tag.getId(), tag);
        }
        for (QualityMonitorTagPO relation : qualityMonitorTagDao.queryByMonitorIds(projectCode, monitorIds)) {
            QualityTagPO tag = tagsById.get(relation.getTagId());
            if (tag != null) {
                result.computeIfAbsent(relation.getMonitorId(), key -> new ArrayList<>())
                        .add(ruleSupport.toTagVO(tag));
            }
        }
        return result;
    }

    private Map<Long, List<QualityMonitorRulePO>> loadRelations(List<Long> monitorIds) {
        Map<Long, List<QualityMonitorRulePO>> result = new HashMap<>();
        for (QualityMonitorRulePO relation : qualityMonitorRuleDao.queryByMonitorIds(monitorIds)) {
            result.computeIfAbsent(relation.getMonitorId(), key -> new ArrayList<>()).add(relation);
        }
        return result;
    }

    private Map<Long, QualityRulePO> loadRulesByIds(long projectCode,
                                                    Map<Long, List<QualityMonitorRulePO>> relations) {
        Set<Long> ruleIds = new LinkedHashSet<>();
        for (List<QualityMonitorRulePO> list : relations.values()) {
            for (QualityMonitorRulePO relation : list) {
                ruleIds.add(relation.getRuleId());
            }
        }
        Map<Long, QualityRulePO> result = new HashMap<>();
        if (ruleIds.isEmpty()) {
            return result;
        }
        for (QualityRulePO rule : qualityRuleDao.queryByIdsAndProjectCode(ruleIds, projectCode)) {
            result.put(rule.getId(), rule);
        }
        return result;
    }

    private Map<String, PublishedQualityTableRow> loadTables(long projectCode, List<QualityMonitorPO> monitors) {
        Set<String> tableIds = new LinkedHashSet<>();
        for (QualityMonitorPO monitor : monitors) {
            if (monitor.getDimensionTableId() != null) {
                tableIds.add(monitor.getDimensionTableId());
            }
        }
        Map<String, PublishedQualityTableRow> result = new LinkedHashMap<>();
        for (PublishedQualityTableRow row : qualityMetadataDao.queryPublishedTablesByIds(
                projectCode, new ArrayList<>(tableIds))) {
            result.put(row.getDimensionTableId(), row);
        }
        return result;
    }

    private Map<String, DimensionTableFieldPO> loadFields(long projectCode, String dimensionTableId) {
        Map<String, DimensionTableFieldPO> result = new HashMap<>();
        for (DimensionTableFieldPO field : qualityMetadataDao.queryFields(projectCode, dimensionTableId)) {
            if (field.getFieldName() != null) {
                result.put(field.getFieldName().toLowerCase(Locale.ROOT), field);
            }
        }
        return result;
    }

    private PublishedQualityTableRow requirePublishedTable(long projectCode, String dimensionTableId) {
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(projectCode, dimensionTableId);
        if (published == null) {
            throw badRequest("目标模型不存在或尚未成功发布");
        }
        return published;
    }

    private DataSource requireDataSource(long projectCode, Integer datasourceId) {
        DataSource dataSource = datasourceId == null ? null : dataSourceDao.queryById(datasourceId);
        if (dataSource == null || dataSource.getProjectCode() != projectCode || dataSource.getType() == null) {
            throw badRequest("目标模型的数据源不存在或不属于当前项目");
        }
        return dataSource;
    }

    private QualityMonitorPO requireMonitor(long projectCode, long id) {
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCode(id, projectCode);
        if (monitor == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return monitor;
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private static String like(String value) {
        return StringUtils.isBlank(value) ? null : "%" + value.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static String actor(User user) {
        if (user == null) {
            return "system";
        }
        return StringUtils.defaultIfBlank(user.getUserName(), String.valueOf(user.getId()));
    }

    private static String message(Throwable throwable) {
        String message = throwable == null ? null : throwable.getMessage();
        if (StringUtils.isBlank(message)) {
            return throwable == null ? "unknown error" : throwable.getClass().getSimpleName();
        }
        return message.trim().length() <= 1000 ? message.trim() : message.trim().substring(0, 1000);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static ServiceException badRequest(String message) {
        return new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
    }

    private static final class ValidatedMonitor {

        private String monitorName;
        private String description;
        private PublishedQualityTableRow published;
        private DataSource dataSource;
        private String whereClause;
        private String ownerName;
        private Boolean blockEnforcementEnabled;
        private List<String> blockPolicy;
        private List<String> alertPolicy;
        private Integer alertGroupId;
        private String workerGroup;
        private String tenantCode;
        private List<QualityRulePO> existingRules;
        private List<Long> existingRuleIds;
        private List<QualityRulePO> newRules;
        private List<DataQualityParameters.CompareDataset> compareDatasets;
    }
}
