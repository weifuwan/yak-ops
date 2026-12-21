package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.dataquality.DataQualityRuleTemplateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTemplateFolderRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityTemplateService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.api.vo.DataQualityTemplateFolderVO;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.entity.QualityTemplateFolderPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityRuleTemplateDao;
import io.yak.ops.dao.repository.quality.QualityTemplateFolderDao;

import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityTemplateServiceImpl implements DataQualityTemplateService {

    private static final Pattern TEMPLATE_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_]{2,64}$");
    private static final int MAX_ENUM_VALUES = 200;

    private final ProjectService projectService;
    private final QualityRuleTemplateDao qualityRuleTemplateDao;
    private final QualityTemplateFolderDao qualityTemplateFolderDao;

    @Override
    public List<DataQualityRuleTemplateVO> listTemplates(User user, long projectCode, Long folderId,
                                                         String keyword, Boolean enabled, Boolean unfiled) {
        authorizeRead(user, projectCode);
        String normalizedKeyword = trimToNull(keyword);
        List<DataQualityRuleTemplateVO> result = new ArrayList<>();
        if (folderId == null) {
            for (DataQualityRuleTemplateVO builtin : builtinTemplates()) {
                if (matchesBuiltin(builtin, normalizedKeyword, enabled)) {
                    result.add(builtin);
                }
            }
        }
        Map<Long, String> folderNames = new HashMap<>();
        for (QualityTemplateFolderPO folder : qualityTemplateFolderDao.queryByProject(projectCode)) {
            folderNames.put(folder.getId(), folder.getFolderName());
        }
        List<QualityRuleTemplatePO> customTemplates = folderId == null && Boolean.TRUE.equals(unfiled)
                ? qualityRuleTemplateDao.queryUnfiledList(projectCode, normalizedKeyword, enabled)
                : qualityRuleTemplateDao.queryList(projectCode, folderId, normalizedKeyword, enabled);
        for (QualityRuleTemplatePO template : customTemplates) {
            result.add(toTemplateVO(template, folderNames));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityRuleTemplateVO createTemplate(User user, long projectCode,
                                                    DataQualityRuleTemplateRequest request) {
        authorizeWrite(user, projectCode);
        validateTemplateRequest(request);
        String code = request.getTemplateCode().trim();
        ensureTemplateCodeAvailable(projectCode, code, null);
        QualityTemplateFolderPO folder = resolveFolder(projectCode, request.getFolderId());
        Date now = new Date();
        QualityRuleTemplatePO template = new QualityRuleTemplatePO();
        template.setProjectCode(projectCode);
        template.setTemplateCode(code);
        template.setTemplateName(request.getTemplateName().trim());
        template.setDescription(trimToNull(request.getDescription()));
        template.setRuleType(request.getRuleType());
        template.setRuleScope(request.getRuleType().getScope());
        template.setQualityDimension(defaultIfBlank(request.getQualityDimension(),
                request.getRuleType().getDimension()));
        template.setParameterSchemaJson(buildParameterSchemaJson(request));
        template.setBuiltin(false);
        template.setEnabled(request.getEnabled() == null ? Boolean.TRUE : request.getEnabled());
        template.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        template.setFolderId(folder == null ? null : folder.getId());
        template.setCreatedBy(actor(user));
        template.setCreateTime(now);
        template.setUpdateTime(now);
        if (qualityRuleTemplateDao.insert(template) <= 0) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        return detailVO(projectCode, template);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityRuleTemplateVO updateTemplate(User user, long projectCode, long templateId,
                                                    DataQualityRuleTemplateRequest request) {
        authorizeWrite(user, projectCode);
        QualityRuleTemplatePO template = requireCustomTemplate(projectCode, templateId);
        validateTemplateRequest(request);
        String code = request.getTemplateCode().trim();
        ensureTemplateCodeAvailable(projectCode, code, templateId);
        QualityTemplateFolderPO folder = resolveFolder(projectCode, request.getFolderId());
        template.setTemplateCode(code);
        template.setTemplateName(request.getTemplateName().trim());
        template.setDescription(trimToNull(request.getDescription()));
        template.setRuleType(request.getRuleType());
        template.setRuleScope(request.getRuleType().getScope());
        template.setQualityDimension(defaultIfBlank(request.getQualityDimension(),
                request.getRuleType().getDimension()));
        template.setParameterSchemaJson(buildParameterSchemaJson(request));
        template.setEnabled(request.getEnabled() == null ? Boolean.TRUE : request.getEnabled());
        template.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        template.setFolderId(folder == null ? null : folder.getId());
        template.setUpdateTime(new Date());
        if (!qualityRuleTemplateDao.updateById(template)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        return detailVO(projectCode, template);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTemplate(User user, long projectCode, long templateId) {
        authorizeWrite(user, projectCode);
        QualityRuleTemplatePO template = requireCustomTemplate(projectCode, templateId);
        if (!qualityRuleTemplateDao.deleteById(template.getId())) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
    }

    @Override
    public List<DataQualityTemplateFolderVO> listFolders(User user, long projectCode) {
        authorizeRead(user, projectCode);
        List<DataQualityTemplateFolderVO> result = new ArrayList<>();
        for (QualityTemplateFolderPO folder : qualityTemplateFolderDao.queryByProject(projectCode)) {
            result.add(toFolderVO(folder));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityTemplateFolderVO createFolder(User user, long projectCode,
                                                    DataQualityTemplateFolderRequest request) {
        authorizeWrite(user, projectCode);
        validateFolderRequest(request);
        long parentId = normalizeParentId(request.getParentId());
        QualityTemplateFolderPO parent = parentId > 0
                ? requireFolder(projectCode, parentId)
                : null;
        ensureFolderNameAvailable(projectCode, parentId, request.getFolderName().trim(), null);
        Date now = new Date();
        QualityTemplateFolderPO folder = new QualityTemplateFolderPO();
        folder.setProjectCode(projectCode);
        folder.setParentId(parent == null ? 0L : parent.getId());
        folder.setFolderName(request.getFolderName().trim());
        folder.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        folder.setCreatedBy(actor(user));
        folder.setCreateTime(now);
        folder.setUpdateTime(now);
        if (qualityTemplateFolderDao.insert(folder) <= 0) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        return toFolderVO(folder);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityTemplateFolderVO updateFolder(User user, long projectCode, long folderId,
                                                    DataQualityTemplateFolderRequest request) {
        authorizeWrite(user, projectCode);
        QualityTemplateFolderPO folder = requireFolder(projectCode, folderId);
        validateFolderRequest(request);
        long parentId = normalizeParentId(request.getParentId());
        if (parentId == folderId) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parentId");
        }
        if (parentId > 0) {
            ensureFolderMoveAllowed(projectCode, folderId, parentId);
        }
        ensureFolderNameAvailable(projectCode, parentId, request.getFolderName().trim(), folderId);
        folder.setParentId(parentId);
        folder.setFolderName(request.getFolderName().trim());
        folder.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        folder.setUpdateTime(new Date());
        if (!qualityTemplateFolderDao.updateById(folder)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        return toFolderVO(folder);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteFolder(User user, long projectCode, long folderId) {
        authorizeWrite(user, projectCode);
        QualityTemplateFolderPO folder = requireFolder(projectCode, folderId);
        if (qualityTemplateFolderDao.countByParentId(projectCode, folderId) > 0
                || qualityRuleTemplateDao.countByFolderId(projectCode, folderId) > 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "folderId");
        }
        if (!qualityTemplateFolderDao.deleteById(folder.getId())) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
    }

    private void validateTemplateRequest(DataQualityRuleTemplateRequest request) {
        if (request == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "request");
        }
        String code = trimToNull(request.getTemplateCode());
        if (code == null || !TEMPLATE_CODE_PATTERN.matcher(code).matches()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateCode");
        }
        String name = trimToNull(request.getTemplateName());
        if (name == null || name.length() > 100) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateName");
        }
        if (request.getDescription() != null && request.getDescription().length() > 500) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "description");
        }
        DataQualityRuleType ruleType = request.getRuleType();
        if (ruleType == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "ruleType");
        }
        if (request.getRuleScope() != null && request.getRuleScope() != ruleType.getScope()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "ruleScope");
        }
        if (request.getFolderId() != null && request.getFolderId() < 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "folderId");
        }
        validateTemplateDefaults(request, ruleType);
    }

    private void validateTemplateDefaults(DataQualityRuleTemplateRequest request,
                                          DataQualityRuleType ruleType) {
        DataQualityComparisonOperator operator = request.getComparisonOperator();
        if (operator == null) {
            operator = DataQualityComparisonOperator.EQ;
        }
        BigDecimal threshold = request.getThreshold();
        BigDecimal thresholdEnd = request.getThresholdEnd();
        if (ruleType == DataQualityRuleType.COLUMN_RANGE) {
            if (threshold == null || thresholdEnd == null || threshold.compareTo(thresholdEnd) > 0) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "threshold");
            }
        } else if (ruleType == DataQualityRuleType.COLUMN_ENUM) {
            List<String> values = normalizeEnumValues(request.getEnumValues());
            if (values.isEmpty()) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "enumValues");
            }
        } else {
            if (threshold == null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "threshold");
            }
            if (operator == DataQualityComparisonOperator.BETWEEN) {
                if (thresholdEnd == null || threshold.compareTo(thresholdEnd) > 0) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "thresholdEnd");
                }
            } else {
                request.setThresholdEnd(null);
            }
            if (ruleType == DataQualityRuleType.CUSTOM_SQL
                    && trimToNull(request.getCustomSql()) == null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "customSql");
            }
        }
        if (request.getRuleType() != DataQualityRuleType.COLUMN_ENUM) {
            request.setEnumValues(Collections.emptyList());
        } else {
            request.setEnumValues(normalizeEnumValues(request.getEnumValues()));
        }
        if (ruleType != DataQualityRuleType.CUSTOM_SQL) {
            request.setCustomSql(null);
        } else {
            String customSql = trimToNull(request.getCustomSql());
            if (customSql != null && customSql.length() > 65535) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "customSql");
            }
            request.setCustomSql(customSql);
        }
    }

    private List<String> normalizeEnumValues(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        if (values.size() > MAX_ENUM_VALUES) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "enumValues");
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String value : values) {
            String normalized = trimToNull(value);
            if (normalized == null) {
                continue;
            }
            if (normalized.length() > 255) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "enumValues");
            }
            if (seen.add(normalized)) {
                result.add(normalized);
            }
        }
        return result;
    }

    private void validateFolderRequest(DataQualityTemplateFolderRequest request) {
        if (request == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "request");
        }
        String name = trimToNull(request.getFolderName());
        if (name == null || name.length() > 100) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "folderName");
        }
        if (request.getParentId() != null && request.getParentId() < 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parentId");
        }
    }

    private void ensureTemplateCodeAvailable(long projectCode, String templateCode, Long excludeId) {
        String normalized = templateCode.trim();
        for (DataQualityRuleTemplateVO builtin : builtinTemplates()) {
            if (builtin.getTemplateCode().equalsIgnoreCase(normalized)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateCode");
            }
        }
        for (QualityRuleTemplatePO existing : qualityRuleTemplateDao.queryByProject(projectCode)) {
            if (excludeId != null && existing.getId().equals(excludeId)) {
                continue;
            }
            if (existing.getTemplateCode() != null
                    && existing.getTemplateCode().equalsIgnoreCase(normalized)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateCode");
            }
        }
    }

    private QualityTemplateFolderPO resolveFolder(long projectCode, Long folderId) {
        if (folderId == null || folderId == 0L) {
            return null;
        }
        if (folderId < 0) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "folderId");
        }
        return requireFolder(projectCode, folderId);
    }

    private QualityTemplateFolderPO requireFolder(long projectCode, long folderId) {
        QualityTemplateFolderPO folder = qualityTemplateFolderDao.queryByIdAndProjectCode(folderId, projectCode);
        if (folder == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "folderId");
        }
        return folder;
    }

    private void ensureFolderMoveAllowed(long projectCode, long folderId, long newParentId) {
        Set<Long> visited = new HashSet<>();
        long currentId = newParentId;
        while (currentId > 0) {
            if (currentId == folderId) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parentId");
            }
            if (!visited.add(currentId)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "parentId");
            }
            QualityTemplateFolderPO current = requireFolder(projectCode, currentId);
            currentId = current.getParentId() == null ? 0L : current.getParentId();
        }
    }

    private void ensureFolderNameAvailable(long projectCode, long parentId, String folderName,
                                           Long excludeId) {
        if (qualityTemplateFolderDao.queryByName(projectCode, parentId, folderName, excludeId) != null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "folderName");
        }
    }

    private QualityRuleTemplatePO requireCustomTemplate(long projectCode, long templateId) {
        QualityRuleTemplatePO template = qualityRuleTemplateDao.queryByIdAndProjectCode(
                templateId, projectCode);
        if (template == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (Boolean.TRUE.equals(template.getBuiltin())) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "builtin");
        }
        return template;
    }

    private DataQualityRuleTemplateVO detailVO(long projectCode, QualityRuleTemplatePO template) {
        Map<Long, String> folderNames = new HashMap<>();
        if (template.getFolderId() != null) {
            QualityTemplateFolderPO folder = qualityTemplateFolderDao.queryByIdAndProjectCode(
                    template.getFolderId(), projectCode);
            if (folder != null) {
                folderNames.put(folder.getId(), folder.getFolderName());
            }
        }
        return toTemplateVO(template, folderNames);
    }

    private DataQualityRuleTemplateVO toTemplateVO(QualityRuleTemplatePO template,
                                                   Map<Long, String> folderNames) {
        DataQualityRuleTemplateVO vo = new DataQualityRuleTemplateVO();
        vo.setId(template.getId());
        vo.setTemplateCode(template.getTemplateCode());
        vo.setTemplateName(template.getTemplateName());
        vo.setDescription(template.getDescription());
        vo.setRuleType(template.getRuleType());
        vo.setRuleScope(template.getRuleScope() == null && template.getRuleType() != null
                ? template.getRuleType().getScope()
                : template.getRuleScope());
        vo.setQualityDimension(template.getQualityDimension());
        vo.setBuiltin(Boolean.TRUE.equals(template.getBuiltin()));
        vo.setEnabled(template.getEnabled() == null ? Boolean.TRUE : template.getEnabled());
        vo.setSortOrder(template.getSortOrder() == null ? 0 : template.getSortOrder());
        vo.setFolderId(template.getFolderId());
        vo.setFolderName(template.getFolderId() == null ? null : folderNames.get(template.getFolderId()));
        applyParameterSchema(vo, template.getParameterSchemaJson());
        vo.setCreatedBy(template.getCreatedBy());
        vo.setCreateTime(template.getCreateTime());
        vo.setUpdateTime(template.getUpdateTime());
        return vo;
    }

    private void applyParameterSchema(DataQualityRuleTemplateVO vo, String json) {
        if (StringUtils.isBlank(json)) {
            return;
        }
        try {
            JsonNode node = JSONUtils.parseObject(json);
            if (node == null || !node.isObject()) {
                return;
            }
            JsonNode operator = node.get("comparisonOperator");
            if (operator != null && !operator.isNull()) {
                vo.setComparisonOperator(DataQualityComparisonOperator.fromValue(operator.asText()));
            }
            vo.setThreshold(decimalValue(node.get("threshold")));
            vo.setThresholdEnd(decimalValue(node.get("thresholdEnd")));
            JsonNode enumNode = node.get("enumValues");
            List<String> enumValues = new ArrayList<>();
            if (enumNode != null && enumNode.isArray()) {
                for (JsonNode item : enumNode) {
                    if (item != null && !item.isNull()) {
                        enumValues.add(item.asText());
                    }
                }
            }
            vo.setEnumValues(enumValues);
            JsonNode customSql = node.get("customSql");
            if (customSql != null && !customSql.isNull()) {
                vo.setCustomSql(customSql.asText());
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static BigDecimal decimalValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            if (node.isNumber()) {
                return node.decimalValue();
            }
            String text = trimToNull(node.asText());
            return text == null ? null : new BigDecimal(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String buildParameterSchemaJson(DataQualityRuleTemplateRequest request) {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("comparisonOperator", request.getComparisonOperator() == null
                ? DataQualityComparisonOperator.EQ.name()
                : request.getComparisonOperator().name());
        defaults.put("threshold", request.getThreshold());
        defaults.put("thresholdEnd", request.getThresholdEnd());
        defaults.put("enumValues", request.getEnumValues());
        defaults.put("customSql", request.getCustomSql());
        return JSONUtils.toJsonString(defaults);
    }

    private List<DataQualityRuleTemplateVO> builtinTemplates() {
        List<DataQualityRuleTemplateVO> result = new ArrayList<>();
        for (DataQualityRuleType ruleType : DataQualityRuleType.values()) {
            DataQualityRuleTemplateVO vo = new DataQualityRuleTemplateVO();
            vo.setTemplateCode(ruleType.name());
            vo.setTemplateName(builtinName(ruleType));
            vo.setDescription(builtinDescription(ruleType));
            vo.setRuleType(ruleType);
            vo.setRuleScope(ruleType.getScope());
            vo.setQualityDimension(ruleType.getDimension());
            vo.setBuiltin(true);
            vo.setEnabled(true);
            vo.setSortOrder(ruleType.ordinal());
            applyBuiltinDefaults(vo, ruleType);
            result.add(vo);
        }
        return result;
    }

    private void applyBuiltinDefaults(DataQualityRuleTemplateVO vo, DataQualityRuleType ruleType) {
        switch (ruleType) {
            case TABLE_ROW_COUNT:
                vo.setComparisonOperator(DataQualityComparisonOperator.GT);
                vo.setThreshold(BigDecimal.ZERO);
                break;
            case COLUMN_NOT_NULL:
            case COLUMN_UNIQUE:
                vo.setComparisonOperator(DataQualityComparisonOperator.GTE);
                vo.setThreshold(new BigDecimal("100"));
                break;
            case COLUMN_RANGE:
                vo.setComparisonOperator(DataQualityComparisonOperator.EQ);
                vo.setThreshold(BigDecimal.ZERO);
                vo.setThresholdEnd(new BigDecimal("100"));
                break;
            case COLUMN_ENUM:
                vo.setComparisonOperator(DataQualityComparisonOperator.EQ);
                vo.setEnumValues(Collections.emptyList());
                break;
            case CUSTOM_SQL:
                vo.setComparisonOperator(DataQualityComparisonOperator.GT);
                vo.setThreshold(BigDecimal.ZERO);
                break;
            default:
                break;
        }
    }

    private static String builtinName(DataQualityRuleType ruleType) {
        switch (ruleType) {
            case TABLE_ROW_COUNT:
                return "表行数校验";
            case COLUMN_NOT_NULL:
                return "字段非空率校验";
            case COLUMN_UNIQUE:
                return "字段唯一率校验";
            case COLUMN_RANGE:
                return "字段数值范围校验";
            case COLUMN_ENUM:
                return "字段枚举值校验";
            case CUSTOM_SQL:
                return "自定义 SQL 校验";
            default:
                return ruleType.name();
        }
    }

    private static String builtinDescription(DataQualityRuleType ruleType) {
        switch (ruleType) {
            case TABLE_ROW_COUNT:
                return "统计目标表满足条件的数据行数并校验阈值。";
            case COLUMN_NOT_NULL:
                return "统计字段非空占比，默认要求达到 100%。";
            case COLUMN_UNIQUE:
                return "统计字段非空值去重占比，默认要求达到 100%。";
            case COLUMN_RANGE:
                return "统计字段取值超出指定范围的行数，默认范围为 0 ~ 100。";
            case COLUMN_ENUM:
                return "统计字段非空值不在允许枚举集合内的行数；使用时填写允许值。";
            case CUSTOM_SQL:
                return "执行只读 SELECT 聚合查询并以首行首列数值作为指标。";
            default:
                return "";
        }
    }

    private boolean matchesBuiltin(DataQualityRuleTemplateVO builtin, String keyword, Boolean enabled) {
        if (Boolean.FALSE.equals(enabled)) {
            return false;
        }
        if (keyword == null) {
            return true;
        }
        String lower = keyword.toLowerCase(Locale.ROOT);
        return containsIgnoreCase(builtin.getTemplateCode(), lower)
                || containsIgnoreCase(builtin.getTemplateName(), lower)
                || containsIgnoreCase(builtin.getDescription(), lower);
    }

    private static boolean containsIgnoreCase(String value, String lowerKeyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerKeyword);
    }

    private DataQualityTemplateFolderVO toFolderVO(QualityTemplateFolderPO folder) {
        DataQualityTemplateFolderVO vo = new DataQualityTemplateFolderVO();
        vo.setId(folder.getId());
        vo.setParentId(folder.getParentId() == null ? 0L : folder.getParentId());
        vo.setFolderName(folder.getFolderName());
        vo.setSortOrder(folder.getSortOrder() == null ? 0 : folder.getSortOrder());
        vo.setCreatedBy(folder.getCreatedBy());
        vo.setCreateTime(folder.getCreateTime());
        vo.setUpdateTime(folder.getUpdateTime());
        return vo;
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private static long normalizeParentId(Long parentId) {
        return parentId == null ? 0L : parentId;
    }

    private static String actor(User user) {
        String name = user == null ? null : user.getUserName();
        return truncate(defaultIfBlank(name, "system"), 128);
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

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
