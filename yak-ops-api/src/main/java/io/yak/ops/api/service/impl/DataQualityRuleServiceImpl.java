package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchGenerateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchStatusRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityMonitorService;
import io.yak.ops.api.service.DataQualityRuleService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityRuleVO;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;
import io.yak.ops.plugin.task.dataquality.DataQualityTemplateCatalog;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityRuleServiceImpl implements DataQualityRuleService {

    private final ProjectService projectService;
    private final QualityMetadataDao qualityMetadataDao;
    private final DataSourceDao dataSourceDao;
    private final QualityRuleDao qualityRuleDao;
    private final QualityMonitorRuleDao qualityMonitorRuleDao;
    private final QualityTagDao qualityTagDao;
    private final QualityRuleTagDao qualityRuleTagDao;
    private final DataQualityRuleSupport ruleSupport;
    private final DataQualityMonitorService monitorService;

    @Override
    public PageInfo<DataQualityRuleVO> listRules(User user, long projectCode, int pageNo, int pageSize,
                                                 String keyword, String tableKeyword, String templateCode,
                                                 DataQualityRuleScope ruleScope, DataQualitySeverity severity,
                                                 DataQualityQualityDimension qualityDimension, Boolean enabled,
                                                 Integer datasourceId, String dimensionTableId, Long monitorId,
                                                 Boolean linked, Long tagId) {
        authorizeRead(user, projectCode);
        String keywordLike = like(keyword);
        Long keywordId = null;
        String keywordText = StringUtils.trimToNull(keyword);
        if (keywordText != null) {
            try {
                keywordId = Long.valueOf(keywordText);
            } catch (NumberFormatException ignored) {
                keywordId = null;
            }
        }
        IPage<QualityRulePO> page = qualityRuleDao.queryRulePage(
                new Page<QualityRulePO>(pageNo, pageSize), projectCode, keywordLike, keywordId,
                like(tableKeyword), StringUtils.trimToNull(templateCode),
                ruleScope == null ? null : ruleScope.name(),
                severity == null ? null : severity.name(),
                qualityDimension == null ? null : qualityDimension.name(),
                enabled, datasourceId, StringUtils.trimToNull(dimensionTableId), monitorId, linked, tagId);
        Map<String, PublishedQualityTableRow> tables = loadTables(projectCode, page.getRecords());
        List<Long> ruleIds = new ArrayList<>(page.getRecords().size());
        for (QualityRulePO rule : page.getRecords()) {
            ruleIds.add(rule.getId());
        }
        Map<Long, List<DataQualityTagVO>> tagMap = loadTagMap(projectCode, ruleIds);
        List<DataQualityRuleVO> rows = new ArrayList<>(page.getRecords().size());
        for (QualityRulePO rule : page.getRecords()) {
            DataQualityRuleVO vo = ruleSupport.toRuleVO(rule, tables.get(rule.getDimensionTableId()));
            vo.setTags(tagMap.getOrDefault(rule.getId(), new ArrayList<>()));
            rows.add(vo);
        }
        PageInfo<DataQualityRuleVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataQualityRuleVO getRule(User user, long projectCode, long id) {
        authorizeRead(user, projectCode);
        QualityRulePO rule = requireRule(projectCode, id);
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(
                projectCode, rule.getDimensionTableId());
        DataQualityRuleVO vo = ruleSupport.toRuleVO(rule, published);
        vo.setTags(loadTagMap(projectCode, Collections.singletonList(rule.getId()))
                .getOrDefault(rule.getId(), new ArrayList<>()));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityRuleVO createRule(User user, long projectCode, DataQualityRuleRequest request) {
        authorizeWrite(user, projectCode);
        if (request == null || StringUtils.isBlank(request.getDimensionTableId())) {
            throw badRequest("请选择已发布的模型");
        }
        PublishedQualityTableRow published = requirePublishedTable(projectCode, request.getDimensionTableId().trim());
        DataSource dataSource = requireDataSource(projectCode, published.getDatasourceId());
        Map<String, DimensionTableFieldPO> fields = loadFields(projectCode, published.getDimensionTableId());
        QualityRulePO rule = ruleSupport.validateAndBuildRule(
                request, published, fields, dataSource, null, published.getTableOwner(), actor(user));
        if (qualityRuleDao.existsRuleName(projectCode, published.getDimensionTableId(),
                rule.getRuleName(), null)) {
            throw badRequest("当前模型下已存在同名规则");
        }
        Date now = new Date();
        rule.setProjectCode(projectCode);
        rule.setCreateTime(now);
        rule.setUpdateTime(now);
        qualityRuleDao.insert(rule);
        return ruleSupport.toRuleVO(rule, published);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityRuleVO updateRule(User user, long projectCode, long id, DataQualityRuleRequest request) {
        authorizeWrite(user, projectCode);
        QualityRulePO existing = requireRule(projectCode, id);
        if (request == null) {
            throw badRequest("规则参数不能为空");
        }
        String targetId = StringUtils.isNotBlank(request.getDimensionTableId())
                ? request.getDimensionTableId().trim()
                : existing.getDimensionTableId();
        if (!existing.getDimensionTableId().equals(targetId)) {
            throw badRequest("规则目标模型创建后不可修改");
        }
        PublishedQualityTableRow published = requirePublishedTable(projectCode, targetId);
        DataSource dataSource = requireDataSource(projectCode, published.getDatasourceId());
        Map<String, DimensionTableFieldPO> fields = loadFields(projectCode, published.getDimensionTableId());
        QualityRulePO updated = ruleSupport.validateAndBuildRule(
                request, published, fields, dataSource, id,
                StringUtils.defaultIfBlank(existing.getOwnerName(), published.getTableOwner()), actor(user));
        if (qualityRuleDao.existsRuleName(projectCode, published.getDimensionTableId(),
                updated.getRuleName(), id)) {
            throw badRequest("当前模型下已存在同名规则");
        }
        updated.setId(id);
        updated.setProjectCode(projectCode);
        updated.setConfigSource(existing.getConfigSource());
        updated.setCreatedBy(existing.getCreatedBy());
        updated.setCreateTime(existing.getCreateTime());
        updated.setUpdatedBy(actor(user));
        updated.setUpdateTime(new Date());
        if (!qualityRuleDao.updateById(updated)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        DataQualityRuleVO vo = ruleSupport.toRuleVO(updated, published);
        vo.setTags(loadTagMap(projectCode, Collections.singletonList(id))
                .getOrDefault(id, new ArrayList<>()));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRule(User user, long projectCode, long id) {
        authorizeWrite(user, projectCode);
        requireRule(projectCode, id);
        qualityMonitorRuleDao.deleteByRuleId(projectCode, id);
        qualityRuleTagDao.deleteByRuleId(projectCode, id);
        if (!qualityRuleDao.deleteById(id)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateBatchStatus(User user, long projectCode, DataQualityRuleBatchStatusRequest request) {
        authorizeWrite(user, projectCode);
        if (request == null || request.getIds() == null || request.getIds().isEmpty()) {
            throw badRequest("请选择需要操作的规则");
        }
        if (request.getEnabled() == null) {
            throw badRequest("缺少启用状态");
        }
        if (request.getIds().size() > 200) {
            throw badRequest("单次最多操作 200 条规则");
        }
        Set<Long> ids = new LinkedHashSet<>(request.getIds());
        List<QualityRulePO> rules = qualityRuleDao.queryByIdsAndProjectCode(ids, projectCode);
        if (rules.size() != ids.size()) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        Date now = new Date();
        for (QualityRulePO rule : rules) {
            rule.setEnabled(request.getEnabled());
            rule.setUpdatedBy(actor(user));
            rule.setUpdateTime(now);
            if (!qualityRuleDao.updateById(rule)) {
                throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> batchGenerateRules(User user, long projectCode,
                                                  DataQualityRuleBatchGenerateRequest request) {
        authorizeWrite(user, projectCode);
        if (request == null) {
            throw badRequest("批量配置参数不能为空");
        }
        String templateCode = StringUtils.trimToNull(request.getTemplateCode());
        if (templateCode == null) {
            throw badRequest("请选择规则模板");
        }
        DataQualityTemplateCatalog.Template template = DataQualityTemplateCatalog.get(templateCode);
        if (template == null) {
            throw badRequest("不支持的质量规则模板：" + templateCode);
        }
        List<String> tableIds = normalizeBatchTableIds(request.getDimensionTableIds());
        boolean column = template.getScope() == DataQualityRuleScope.COLUMN;
        Map<String, String> fieldNames = request.getFieldNames();
        if (column && (fieldNames == null || !fieldNames.keySet().containsAll(tableIds))) {
            throw badRequest("字段级模板需要为每张表选择字段");
        }
        Map<String, PublishedQualityTableRow> publishedTables = new LinkedHashMap<>();
        for (PublishedQualityTableRow row : qualityMetadataDao.queryPublishedTablesByIds(projectCode, tableIds)) {
            publishedTables.put(row.getDimensionTableId(), row);
        }
        Map<Integer, DataSource> dataSources = new LinkedHashMap<>();
        List<QualityRulePO> rulesToCreate = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String actor = actor(user);
        String suffix = StringUtils.trimToEmpty(request.getNameSuffix());
        Date now = new Date();
        for (String tableId : tableIds) {
            PublishedQualityTableRow published = publishedTables.get(tableId);
            if (published == null) {
                errors.add("模型 " + tableId + " 不存在或尚未成功发布");
                continue;
            }
            String tableLabel = batchTableName(published);
            DataSource dataSource = resolveBatchDataSource(projectCode, published, dataSources);
            if (dataSource == null) {
                errors.add(tableLabel + "：目标模型的数据源不存在或不属于当前项目");
                continue;
            }
            List<QualityRulePO> existingRules = qualityRuleDao.queryByDimensionTableId(projectCode, tableId);
            String field = column ? StringUtils.trimToEmpty(fieldNames.get(tableId)) : null;
            String ruleName = tableLabel + (column ? "_" + field : "") + "_" + template.getName() + suffix;
            DataQualityRuleRequest candidate = batchRuleRequest(tableId, ruleName, request, template);
            candidate.setFieldName(field);
            Map<String, DimensionTableFieldPO> fields = column
                    ? loadFields(projectCode, tableId) : Collections.emptyMap();
            QualityRulePO rule;
            try {
                rule = ruleSupport.validateAndBuildRule(candidate, published, fields, dataSource,
                        null, published.getTableOwner(), actor);
            } catch (ServiceException exception) {
                errors.add(tableLabel + "：" + exception.getMessage());
                continue;
            }
            if (hasExistingTemplateRule(existingRules, rule)) {
                skipped.add(tableLabel + (column ? "." + field : "") + "：已存在同模板规则");
                continue;
            }
            boolean nameExists = false;
            for (QualityRulePO existing : existingRules) {
                if (StringUtils.equals(existing.getRuleName(), ruleName)) {
                    nameExists = true;
                    break;
                }
            }
            if (nameExists) {
                errors.add(tableLabel + "：当前模型下已存在同名规则 " + ruleName);
                continue;
            }
            rule.setProjectCode(projectCode);
            rule.setCreatedBy(actor);
            rule.setUpdatedBy(actor);
            rule.setCreateTime(now);
            rule.setUpdateTime(now);
            rulesToCreate.add(rule);
        }
        if (!errors.isEmpty()) {
            throw badRequest("批量生成校验失败：" + String.join("；", errors));
        }
        List<DataQualityRuleVO> created = new ArrayList<>(rulesToCreate.size());
        for (QualityRulePO rule : rulesToCreate) {
            qualityRuleDao.insert(rule);
            Long monitorId = request.getMonitorIds() == null
                    ? null : request.getMonitorIds().get(rule.getDimensionTableId());
            if (monitorId != null) {
                monitorService.attachGeneratedRule(user, projectCode, monitorId, rule.getId());
            }
            created.add(ruleSupport.toRuleVO(rule, publishedTables.get(rule.getDimensionTableId())));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("createdCount", created.size());
        result.put("skippedCount", skipped.size());
        result.put("created", created);
        result.put("skipped", skipped);
        return result;
    }

    @Override
    public List<DataQualityRuleVO> listRulesByIds(long projectCode, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        List<QualityRulePO> rules = qualityRuleDao.queryByIdsAndProjectCode(ids, projectCode);
        Map<String, PublishedQualityTableRow> tables = loadTables(projectCode, rules);
        List<Long> ruleIds = new ArrayList<>(rules.size());
        for (QualityRulePO rule : rules) {
            ruleIds.add(rule.getId());
        }
        Map<Long, List<DataQualityTagVO>> tagMap = loadTagMap(projectCode, ruleIds);
        List<DataQualityRuleVO> result = new ArrayList<>();
        for (QualityRulePO rule : rules) {
            DataQualityRuleVO vo = ruleSupport.toRuleVO(rule, tables.get(rule.getDimensionTableId()));
            vo.setTags(tagMap.getOrDefault(rule.getId(), new ArrayList<>()));
            result.add(vo);
        }
        return result;
    }

    private List<String> normalizeBatchTableIds(List<String> dimensionTableIds) {
        if (dimensionTableIds == null || dimensionTableIds.isEmpty()) {
            throw badRequest("请选择需要配置规则的模型");
        }
        if (dimensionTableIds.size() > 200) {
            throw badRequest("单次最多选择 200 个模型");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String dimensionTableId : dimensionTableIds) {
            String normalized = StringUtils.trimToNull(dimensionTableId);
            if (normalized == null) {
                throw badRequest("模型编号不能为空");
            }
            if (!ids.add(normalized)) {
                throw badRequest("模型不能重复选择：" + normalized);
            }
        }
        return new ArrayList<>(ids);
    }

    private DataSource resolveBatchDataSource(long projectCode, PublishedQualityTableRow published,
                                              Map<Integer, DataSource> cache) {
        Integer datasourceId = published.getDatasourceId();
        if (datasourceId == null) {
            return null;
        }
        if (cache.containsKey(datasourceId)) {
            return cache.get(datasourceId);
        }
        DataSource dataSource = dataSourceDao.queryById(datasourceId);
        if (dataSource == null || dataSource.getProjectCode() != projectCode || dataSource.getType() == null) {
            cache.put(datasourceId, null);
            return null;
        }
        cache.put(datasourceId, dataSource);
        return dataSource;
    }

    private static String batchTableName(PublishedQualityTableRow published) {
        return StringUtils.defaultIfBlank(StringUtils.defaultIfBlank(
                published.getDimensionTableName(), published.getTargetTable()), published.getDimensionTableId());
    }

    private static DataQualityRuleRequest batchRuleRequest(String dimensionTableId, String ruleName,
                                                           DataQualityRuleBatchGenerateRequest request,
                                                           DataQualityTemplateCatalog.Template template) {
        DataQualityRuleRequest candidate = new DataQualityRuleRequest();
        candidate.setDimensionTableId(dimensionTableId);
        candidate.setRuleName(ruleName);
        candidate.setTemplateCode(template.getCode());
        candidate.setQualityDimension(request.getQualityDimension());
        candidate.setSeverity(request.getSeverity());
        candidate.setThresholds(request.getThresholds());
        candidate.setParams(request.getParams());
        candidate.setDescription(request.getDescription());
        candidate.setEnabled(request.getEnabled());
        return candidate;
    }

    private static boolean hasExistingTemplateRule(List<QualityRulePO> existingRules, QualityRulePO candidate) {
        for (QualityRulePO rule : existingRules) {
            if (StringUtils.equalsIgnoreCase(rule.getTemplateCode(), candidate.getTemplateCode())
                    && StringUtils.equalsIgnoreCase(StringUtils.trimToNull(rule.getFieldName()),
                            StringUtils.trimToNull(candidate.getFieldName()))) {
                return true;
            }
        }
        return false;
    }

    private Map<Long, List<DataQualityTagVO>> loadTagMap(long projectCode, List<Long> ruleIds) {
        Map<Long, List<DataQualityTagVO>> result = new LinkedHashMap<>();
        if (ruleIds == null || ruleIds.isEmpty()) {
            return result;
        }
        Map<Long, QualityTagPO> tagsById = new LinkedHashMap<>();
        for (QualityTagPO tag : qualityTagDao.queryByProjectCode(projectCode)) {
            tagsById.put(tag.getId(), tag);
        }
        for (QualityRuleTagPO relation : qualityRuleTagDao.queryByRuleIds(projectCode, ruleIds)) {
            QualityTagPO tag = tagsById.get(relation.getTagId());
            if (tag != null) {
                result.computeIfAbsent(relation.getRuleId(), key -> new ArrayList<>())
                        .add(ruleSupport.toTagVO(tag));
            }
        }
        return result;
    }

    private Map<String, PublishedQualityTableRow> loadTables(long projectCode, List<QualityRulePO> rules) {
        Set<String> tableIds = new LinkedHashSet<>();
        for (QualityRulePO rule : rules) {
            if (rule.getDimensionTableId() != null) {
                tableIds.add(rule.getDimensionTableId());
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
        Map<String, DimensionTableFieldPO> result = new LinkedHashMap<>();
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

    private QualityRulePO requireRule(long projectCode, long id) {
        QualityRulePO rule = qualityRuleDao.queryByIdAndProjectCode(id, projectCode);
        if (rule == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return rule;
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

    private static ServiceException badRequest(String message) {
        return new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
    }
}
