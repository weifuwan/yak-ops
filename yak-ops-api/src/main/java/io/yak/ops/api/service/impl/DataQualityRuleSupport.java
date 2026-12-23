package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.vo.DataQualityIssueHandlingVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.api.vo.DataQualityRuleThresholdVO;
import io.yak.ops.api.vo.DataQualityRuleVO;
import io.yak.ops.api.vo.DataQualityRunRecordVO;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.common.enums.DataQualityCompareMode;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityThresholdLevel;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.enums.DimensionDataTypeEnum;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.model.QualityRuleExecutionRow;
import io.yak.ops.plugin.task.dataquality.DataQualityMetricEvaluator;
import io.yak.ops.plugin.task.dataquality.DataQualityParameters;
import io.yak.ops.plugin.task.dataquality.DataQualitySqlCompiler;
import io.yak.ops.plugin.task.dataquality.DataQualityTemplateCatalog;

import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;

/** Shared V1 quality rule validation, snapshot building and VO conversion. */
@Component
public class DataQualityRuleSupport {

    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 300;
    private static final int MAX_RULE_NAME_LENGTH = 200;
    private static final int MAX_DESCRIPTION_LENGTH = 500;
    private static final String PROBE_BUSINESS_DATE = "2026-01-01";
    private static final Set<DimensionDataTypeEnum> REGEX_FIELD_TYPES = EnumSet.of(
            DimensionDataTypeEnum.CHAR, DimensionDataTypeEnum.VARCHAR,
            DimensionDataTypeEnum.STRING, DimensionDataTypeEnum.TEXT);
    private static final Set<DimensionDataTypeEnum> FRESHNESS_FIELD_TYPES = EnumSet.of(
            DimensionDataTypeEnum.DATE, DimensionDataTypeEnum.DATETIME,
            DimensionDataTypeEnum.TIMESTAMP);

    private final DataQualitySqlCompiler compiler = new DataQualitySqlCompiler();

    public QualityRulePO validateAndBuildRule(DataQualityRuleRequest request, PublishedQualityTableRow published,
                                              Map<String, DimensionTableFieldPO> fields, DataSource dataSource,
                                              Long excludeRuleId, String defaultOwner, String actor) {
        if (request == null) {
            throw badRequest("规则参数不能为空");
        }
        if (StringUtils.isNotBlank(request.getDimensionTableId())
                && !published.getDimensionTableId().equals(request.getDimensionTableId().trim())) {
            throw badRequest("规则目标模型与当前模型不一致");
        }
        DataQualityTemplateCatalog.Template template = DataQualityTemplateCatalog.get(request.getTemplateCode());
        if (template == null) {
            throw badRequest("不支持的质量规则模板：" + request.getTemplateCode());
        }
        String ruleName = StringUtils.trimToNull(request.getRuleName());
        if (ruleName == null || ruleName.length() > MAX_RULE_NAME_LENGTH) {
            throw badRequest("规则名称不能为空且不能超过 " + MAX_RULE_NAME_LENGTH + " 个字符");
        }
        String description = StringUtils.trimToNull(request.getDescription());
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw badRequest("规则描述不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符");
        }
        String fieldName = resolveFieldName(request.getFieldName(), template.getScope(), fields);
        validateTemplateFieldType(template.getCode(), fieldName, fields);
        DataQualityQualityDimension dimension = request.getQualityDimension() == null
                ? template.getDimension()
                : request.getQualityDimension();
        DataQualitySeverity severity = request.getSeverity() == null
                ? DataQualitySeverity.WEAK
                : request.getSeverity();
        DataQualityCompareMode compareMode = request.getCompareMode() == null
                ? DataQualityCompareMode.FIXED
                : request.getCompareMode();
        Integer baselineDays = request.getBaselineDays() == null ? 1 : request.getBaselineDays();
        if (baselineDays == null || baselineDays < 1 || baselineDays > 90) {
            throw badRequest("基准天数必须在 1-90 之间");
        }
        if (compareMode != DataQualityCompareMode.FIXED && !template.isSupportsHistoricalBaseline()) {
            throw badRequest("该规则模板不支持周期差值/比率比较方式");
        }
        List<DataQualityParameters.Threshold> thresholds = validateThresholds(template, request.getThresholds());
        Map<String, Object> params = validateParams(template, request.getParams(), thresholds);
        String thresholdsJson = JSONUtils.toJsonString(thresholds);
        String thresholdSummary = DataQualityMetricEvaluator.summarizeThresholds(
                thresholdSummaryName(template.getName(), compareMode, baselineDays), thresholds);
        String paramsJson = params.isEmpty() ? null : JSONUtils.toJsonString(params);

        QualityRulePO rule = new QualityRulePO();
        rule.setDimensionTableId(published.getDimensionTableId());
        rule.setFieldName(fieldName);
        rule.setRuleName(ruleName);
        rule.setTemplateCode(template.getCode());
        rule.setTemplateName(template.getName());
        rule.setRuleScope(template.getScope());
        rule.setQualityDimension(dimension);
        rule.setSeverity(severity);
        rule.setCompareMode(compareMode);
        rule.setBaselineDays(baselineDays);
        rule.setThresholdsJson(thresholdsJson);
        rule.setThresholdSummary(thresholdSummary);
        rule.setParamsJson(paramsJson);
        rule.setDescription(description);
        rule.setEnabled(request.getEnabled() == null ? Boolean.TRUE : request.getEnabled());
        rule.setConfigSource("DATA_QUALITY");
        String owner = StringUtils.trimToNull(request.getOwner());
        if (owner == null) {
            owner = StringUtils.isNotBlank(defaultOwner) ? defaultOwner.trim() : actor;
        }
        rule.setOwnerName(truncate(owner, 128));
        rule.setCreatedBy(actor);
        rule.setUpdatedBy(actor);
        validateRuleCompile(rule, published, dataSource, null);
        return rule;
    }

    public void validateWhereClause(PublishedQualityTableRow published, DataSource dataSource, String whereClause) {
        String normalized = StringUtils.trimToNull(whereClause);
        if (normalized == null) {
            return;
        }
        DataQualityParameters parameters = baseParameters(published, dataSource, normalized);
        DataQualityParameters.Rule probe = new DataQualityParameters.Rule();
        probe.setRuleId(0L);
        probe.setRuleName("where validation");
        probe.setTemplateCode("TABLE_ROW_COUNT_FIXED");
        probe.setTemplateName("表行数-固定值");
        probe.setRuleScope(DataQualityRuleScope.TABLE.name());
        probe.setFieldName(null);
        probe.setThresholds(defaultThresholds());
        probe.setParams(new LinkedHashMap<>());
        probe.setEnabled(true);
        try {
            compiler.compile(parameters, probe);
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception.getMessage());
        }
    }

    public void validateMonitorRules(List<QualityRulePO> rules, PublishedQualityTableRow published,
                                     DataSource dataSource, String whereClause) {
        validateMonitorRules(rules, published, dataSource, whereClause, Collections.emptyList());
    }

    public void validateMonitorRules(List<QualityRulePO> rules, PublishedQualityTableRow published,
                                     DataSource dataSource, String whereClause,
                                     List<DataQualityParameters.CompareDataset> compareDatasets) {
        String normalizedWhere = StringUtils.trimToNull(whereClause);
        for (QualityRulePO rule : rules) {
            validateRuleCompile(rule, published, dataSource, normalizedWhere, compareDatasets);
        }
    }

    public String buildSkeletonSnapshot(QualityMonitorPO monitor, PublishedQualityTableRow published,
                                        DataSource dataSource, List<QualityRulePO> rules) {
        return buildSkeletonSnapshot(monitor, published, dataSource, rules, Collections.emptyList());
    }

    public String buildSkeletonSnapshot(QualityMonitorPO monitor, PublishedQualityTableRow published,
                                        DataSource dataSource, List<QualityRulePO> rules,
                                        List<DataQualityParameters.CompareDataset> compareDatasets) {
        DataQualityParameters parameters = baseParameters(published, dataSource, monitor.getWhereClause());
        parameters.setMonitorId(monitor.getId());
        parameters.setMonitorName(monitor.getMonitorName());
        parameters.setOwner(monitor.getOwnerName());
        parameters.setQueryTimeoutSeconds(DEFAULT_QUERY_TIMEOUT_SECONDS);
        parameters.setBlockPolicy(parseStringList(monitor.getBlockPolicyJson()));
        parameters.setAlertPolicy(parseStringList(monitor.getAlertPolicyJson()));
        parameters.setCompareDatasets(compareDatasets == null ? Collections.emptyList() : compareDatasets);
        List<DataQualityParameters.Rule> skeletonRules = new ArrayList<>();
        for (QualityRulePO rule : rules) {
            DataQualityParameters.Rule snapshotRule = toSnapshotRule(rule);
            snapshotRule.setEnabled(true);
            skeletonRules.add(snapshotRule);
        }
        parameters.setRules(skeletonRules);
        return JSONUtils.toJsonString(parameters);
    }

    public List<String> parseStringList(String json) {
        if (StringUtils.isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            return JSONUtils.toList(json, String.class);
        } catch (RuntimeException exception) {
            return new ArrayList<>();
        }
    }

    public DataQualityRuleVO toRuleVO(QualityRulePO rule, PublishedQualityTableRow published) {
        DataQualityRuleVO vo = new DataQualityRuleVO();
        vo.setId(rule.getId());
        vo.setDimensionTableId(rule.getDimensionTableId());
        vo.setFieldName(rule.getFieldName());
        vo.setRuleName(rule.getRuleName());
        vo.setTemplateCode(rule.getTemplateCode());
        vo.setTemplateName(rule.getTemplateName());
        DataQualityTemplateCatalog.Template template = DataQualityTemplateCatalog.get(rule.getTemplateCode());
        vo.setTemplateCategory(template == null ? null : template.getCategory());
        vo.setRuleScope(rule.getRuleScope());
        vo.setQualityDimension(rule.getQualityDimension());
        vo.setQualityDimensionLabel(rule.getQualityDimension() == null ? null
                : rule.getQualityDimension().getLabel());
        vo.setSeverity(rule.getSeverity());
        vo.setCompareMode(rule.getCompareMode());
        vo.setBaselineDays(rule.getBaselineDays());
        vo.setThresholds(parseThresholdVOs(rule.getThresholdsJson()));
        vo.setThresholdSummary(rule.getThresholdSummary());
        vo.setParams(parseParams(rule.getParamsJson()));
        vo.setDescription(rule.getDescription());
        vo.setEnabled(rule.getEnabled());
        vo.setConfigSource(rule.getConfigSource());
        vo.setOwnerName(rule.getOwnerName());
        if (published != null) {
            vo.setDatasourceName(published.getDatasourceName());
            vo.setDatabaseName(published.getDatabaseName());
            vo.setTableName(published.getTargetTable());
            vo.setTableCnName(published.getTableCnName());
            vo.setPublishId(published.getPublishId());
        }
        vo.setCreateTime(rule.getCreateTime());
        vo.setUpdateTime(rule.getUpdateTime());
        return vo;
    }

    public DataQualityTagVO toTagVO(QualityTagPO tag) {
        DataQualityTagVO vo = new DataQualityTagVO();
        vo.setId(tag.getId());
        vo.setTagName(tag.getTagName());
        vo.setColor(tag.getColor());
        vo.setCreateTime(tag.getCreateTime());
        return vo;
    }

    public DataQualityIssueHandlingVO toHandlingVO(QualityIssueHandlingPO handling) {
        DataQualityIssueHandlingVO vo = new DataQualityIssueHandlingVO();
        vo.setId(handling.getId());
        vo.setExecutionId(handling.getExecutionId());
        vo.setRuleExecutionId(handling.getRuleExecutionId());
        vo.setRuleId(handling.getRuleId());
        vo.setHandlingType(handling.getHandlingType());
        vo.setFeedbackType(handling.getFeedbackType());
        vo.setContent(handling.getContent());
        vo.setHandlerName(handling.getHandlerName());
        vo.setHandleTime(handling.getHandleTime());
        vo.setCreateTime(handling.getCreateTime());
        return vo;
    }

    public DataQualityRuleExecutionVO toRuleExecutionVO(QualityRuleExecutionPO row) {
        DataQualityRuleExecutionVO vo = new DataQualityRuleExecutionVO();
        vo.setId(row.getId());
        vo.setExecutionId(row.getExecutionId());
        vo.setRuleId(row.getRuleId());
        vo.setRuleName(row.getRuleName());
        vo.setTemplateCode(row.getTemplateCode());
        vo.setTemplateName(row.getTemplateName());
        vo.setRuleScope(row.getRuleScope());
        vo.setQualityDimension(row.getQualityDimension());
        vo.setQualityDimensionLabel(row.getQualityDimension() == null ? null
                : row.getQualityDimension().getLabel());
        vo.setSeverity(row.getSeverity());
        vo.setFieldName(row.getFieldName());
        vo.setThresholdSummary(row.getThresholdSummary());
        vo.setThresholds(parseThresholdVOs(row.getThresholdsJson()));
        vo.setCheckResult(row.getCheckResult());
        vo.setIssueDisposition(row.getIssueDisposition());
        vo.setHandleStatus(row.getHandleStatus());
        vo.setHandlingCount(0);
        vo.setMetricValue(row.getMetricValue());
        vo.setRawMetricValue(row.getRawMetricValue());
        vo.setBaselineValue(row.getBaselineValue());
        vo.setBaselineDate(row.getBaselineDate());
        vo.setBaselineMissing(row.getBaselineMissing());
        vo.setCompareMetricValue(row.getCompareMetricValue());
        vo.setCompareSql(row.getCompareSql());
        vo.setResultMessage(row.getResultMessage());
        vo.setExecutedSql(row.getExecutedSql());
        vo.setErrorMessage(row.getErrorMessage());
        vo.setStartedAt(row.getStartedAt());
        vo.setFinishedAt(row.getFinishedAt());
        vo.setDurationMs(row.getDurationMs());
        vo.setCreateTime(row.getCreateTime());
        return vo;
    }

    public DataQualityRunRecordVO toRunRecordVO(QualityRuleExecutionRow row) {
        DataQualityRunRecordVO vo = new DataQualityRunRecordVO();
        vo.setId(row.getId());
        vo.setExecutionId(row.getExecutionId());
        vo.setExecutionNo(row.getExecutionNo());
        vo.setRuleId(row.getRuleId());
        vo.setRuleName(row.getRuleName());
        vo.setTemplateCode(row.getTemplateCode());
        vo.setTemplateName(row.getTemplateName());
        vo.setRuleScope(row.getRuleScope());
        vo.setQualityDimension(row.getQualityDimension());
        vo.setQualityDimensionLabel(row.getQualityDimension() == null ? null
                : row.getQualityDimension().getLabel());
        vo.setSeverity(row.getSeverity());
        vo.setFieldName(row.getFieldName());
        vo.setThresholdSummary(row.getThresholdSummary());
        vo.setThresholds(parseThresholdVOs(row.getThresholdsJson()));
        vo.setCheckResult(row.getCheckResult());
        vo.setIssueDisposition(row.getIssueDisposition());
        vo.setHandleStatus(row.getHandleStatus());
        vo.setHandlingCount(row.getHandlingCount());
        vo.setLatestHandlerName(row.getLatestHandlerName());
        vo.setLatestHandleTime(row.getLatestHandleTime());
        vo.setLatestHandlingContent(row.getLatestHandlingContent());
        vo.setMetricValue(row.getMetricValue());
        vo.setResultMessage(row.getResultMessage());
        vo.setExecutedSql(row.getExecutedSql());
        vo.setErrorMessage(row.getErrorMessage());
        vo.setStartedAt(row.getStartedAt());
        vo.setFinishedAt(row.getFinishedAt());
        vo.setDurationMs(row.getDurationMs());
        vo.setMonitorId(row.getMonitorId());
        vo.setMonitorName(row.getMonitorName());
        vo.setDimensionTableId(row.getDimensionTableId());
        vo.setDatasourceId(row.getDatasourceId());
        vo.setDatasourceName(row.getDatasourceName());
        vo.setDatabaseName(row.getDatabaseName());
        vo.setTableName(row.getTableName());
        vo.setTableCnName(row.getTableCnName());
        vo.setTableOwner(row.getTableOwner());
        vo.setBusinessDate(row.getBusinessDate());
        vo.setTriggerType(row.getTriggerType());
        vo.setSourceTaskInstanceId(row.getSourceTaskInstanceId());
        vo.setTaskInstanceId(row.getTaskInstanceId());
        vo.setWorkflowInstanceId(row.getWorkflowInstanceId());
        return vo;
    }

    public DataQualityRuleTemplateVO toTemplateVO(DataQualityTemplateCatalog.Template template) {
        DataQualityRuleTemplateVO vo = new DataQualityRuleTemplateVO();
        vo.setCode(template.getCode());
        vo.setName(template.getName());
        vo.setCategory(template.getCategory());
        vo.setQualityDimension(template.getDimension());
        vo.setQualityDimensionLabel(template.getDimension().getLabel());
        vo.setRuleScope(template.getScope());
        vo.setDescription(template.getDescription());
        vo.setUnit(template.getUnit());
        vo.setSupportsHistoricalBaseline(template.isSupportsHistoricalBaseline());
        List<DataQualityRuleTemplateVO.ParamVO> params = new ArrayList<>();
        for (DataQualityTemplateCatalog.Param param : template.getParams()) {
            DataQualityRuleTemplateVO.ParamVO paramVO = new DataQualityRuleTemplateVO.ParamVO();
            paramVO.setKey(param.getKey());
            paramVO.setLabel(param.getLabel());
            paramVO.setType(param.getType().name());
            paramVO.setRequired(param.isRequired());
            paramVO.setPlaceholder(param.getPlaceholder());
            paramVO.setDefaultValue(param.getDefaultValue());
            params.add(paramVO);
        }
        vo.setParams(params);
        List<DataQualityRuleTemplateVO.ThresholdVO> thresholds = new ArrayList<>();
        for (DataQualityTemplateCatalog.ThresholdDefault threshold : template.getDefaultThresholds()) {
            DataQualityRuleTemplateVO.ThresholdVO thresholdVO = new DataQualityRuleTemplateVO.ThresholdVO();
            thresholdVO.setLevel(threshold.getLevel());
            thresholdVO.setOperator(threshold.getOperator());
            thresholdVO.setOperatorSymbol(threshold.getOperator().getSymbol());
            thresholdVO.setValue(threshold.getValue());
            thresholds.add(thresholdVO);
        }
        vo.setDefaultThresholds(thresholds);
        return vo;
    }

    public List<DataQualityRuleThresholdVO> parseThresholdVOs(String json) {
        List<DataQualityRuleThresholdVO> result = new ArrayList<>();
        if (StringUtils.isBlank(json)) {
            return result;
        }
        try {
            List<DataQualityParameters.Threshold> thresholds = JSONUtils.toList(json,
                    DataQualityParameters.Threshold.class);
            for (DataQualityParameters.Threshold threshold : thresholds) {
                if (threshold == null) {
                    continue;
                }
                DataQualityRuleThresholdVO vo = new DataQualityRuleThresholdVO();
                vo.setLevel(threshold.getLevel());
                vo.setOperator(threshold.getOperator());
                vo.setOperatorSymbol(threshold.getOperator() == null ? null
                        : threshold.getOperator().getSymbol());
                vo.setValue(threshold.getValue());
                result.add(vo);
            }
        } catch (RuntimeException ignored) {
            return new ArrayList<>();
        }
        return result;
    }

    public Map<String, Object> parseParams(String json) {
        if (StringUtils.isBlank(json)) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> parsed = JSONUtils.parseObject(json, new TypeReference<Map<String, Object>>() {
            });
            return parsed == null ? new LinkedHashMap<>() : parsed;
        } catch (RuntimeException exception) {
            return new LinkedHashMap<>();
        }
    }

    private void validateRuleCompile(QualityRulePO rule, PublishedQualityTableRow published,
                                     DataSource dataSource, String whereClause) {
        validateRuleCompile(rule, published, dataSource, whereClause, Collections.emptyList());
    }

    private void validateRuleCompile(QualityRulePO rule, PublishedQualityTableRow published,
                                     DataSource dataSource, String whereClause,
                                     List<DataQualityParameters.CompareDataset> compareDatasets) {
        DataQualityParameters parameters = baseParameters(published, dataSource, whereClause);
        List<DataQualityParameters.CompareDataset> effectiveCompareDatasets = new ArrayList<>();
        if (compareDatasets != null) {
            effectiveCompareDatasets.addAll(compareDatasets);
        }
        if (isCompareTemplate(rule.getTemplateCode()) && effectiveCompareDatasets.isEmpty()) {
            DataQualityParameters.CompareDataset probe = new DataQualityParameters.CompareDataset();
            Object compareName = parseParams(rule.getParamsJson()).get("compareDatasetName");
            probe.setCompareName(compareName == null ? null : compareName.toString());
            probe.setDatabase(published.getDatabaseName());
            probe.setTable(published.getTargetTable());
            effectiveCompareDatasets.add(probe);
        }
        parameters.setCompareDatasets(effectiveCompareDatasets);
        try {
            compiler.compile(parameters, toSnapshotRule(rule));
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception.getMessage());
        }
    }

    private static String thresholdSummaryName(String templateName, DataQualityCompareMode compareMode,
                                               Integer baselineDays) {
        if (compareMode == null || compareMode == DataQualityCompareMode.FIXED) {
            return templateName;
        }
        String label = compareMode == DataQualityCompareMode.PERIOD_RATIO ? "周期比率" : "周期差值";
        int days = baselineDays == null ? 1 : baselineDays;
        return label + "(" + templateName + "·前" + days + "天)";
    }

    private static boolean isCompareTemplate(String templateCode) {
        return "TABLE_ROW_COUNT_COMPARE_DIFF".equals(templateCode)
                || "TABLE_ROW_COUNT_COMPARE_RATIO".equals(templateCode);
    }

    private DataQualityParameters.Rule toSnapshotRule(QualityRulePO rule) {
        DataQualityParameters.Rule snapshotRule = new DataQualityParameters.Rule();
        snapshotRule.setRuleId(rule.getId());
        snapshotRule.setRuleName(rule.getRuleName());
        snapshotRule.setTemplateCode(rule.getTemplateCode());
        snapshotRule.setTemplateName(rule.getTemplateName());
        snapshotRule.setRuleScope(rule.getRuleScope() == null ? null : rule.getRuleScope().name());
        snapshotRule.setQualityDimension(rule.getQualityDimension() == null ? null
                : rule.getQualityDimension().name());
        snapshotRule.setSeverity(rule.getSeverity() == null ? null : rule.getSeverity().name());
        snapshotRule.setCompareMode(rule.getCompareMode() == null ? null : rule.getCompareMode().name());
        snapshotRule.setBaselineDays(rule.getBaselineDays());
        snapshotRule.setFieldName(rule.getFieldName());
        snapshotRule.setOwner(rule.getOwnerName());
        snapshotRule.setThresholds(parseStoredThresholds(rule.getThresholdsJson()));
        snapshotRule.setParams(parseParams(rule.getParamsJson()));
        snapshotRule.setThresholdSummary(rule.getThresholdSummary());
        snapshotRule.setEnabled(rule.getEnabled());
        return snapshotRule;
    }

    private List<DataQualityParameters.Threshold> parseStoredThresholds(String json) {
        if (StringUtils.isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            List<DataQualityParameters.Threshold> thresholds = JSONUtils.toList(json,
                    DataQualityParameters.Threshold.class);
            return thresholds == null ? new ArrayList<>() : thresholds;
        } catch (RuntimeException exception) {
            throw badRequest("规则阈值配置格式不正确");
        }
    }

    private DataQualityParameters baseParameters(PublishedQualityTableRow published, DataSource dataSource,
                                                 String whereClause) {
        DataQualityParameters parameters = new DataQualityParameters();
        parameters.setDatasource(published.getDatasourceId());
        parameters.setType(dataSource.getType().name());
        parameters.setDatabase(published.getDatabaseName());
        parameters.setTable(published.getTargetTable());
        parameters.setBusinessDate(PROBE_BUSINESS_DATE);
        parameters.setWhereClause(StringUtils.trimToNull(whereClause));
        return parameters;
    }

    private List<DataQualityParameters.Threshold> defaultThresholds() {
        List<DataQualityParameters.Threshold> thresholds = new ArrayList<>();
        DataQualityParameters.Threshold normal = new DataQualityParameters.Threshold();
        normal.setLevel(DataQualityThresholdLevel.NORMAL);
        normal.setOperator(DataQualityComparisonOperator.GT);
        normal.setValue("0");
        DataQualityParameters.Threshold red = new DataQualityParameters.Threshold();
        red.setLevel(DataQualityThresholdLevel.RED);
        red.setOperator(DataQualityComparisonOperator.LTE);
        red.setValue("0");
        thresholds.add(normal);
        thresholds.add(red);
        return thresholds;
    }

    private String resolveFieldName(String rawFieldName, DataQualityRuleScope scope,
                                    Map<String, DimensionTableFieldPO> fields) {
        if (scope == DataQualityRuleScope.TABLE) {
            if (StringUtils.isNotBlank(rawFieldName)) {
                throw badRequest("表级规则不能指定字段");
            }
            return null;
        }
        String requested = StringUtils.trimToNull(rawFieldName);
        if (requested == null) {
            throw badRequest("字段级规则必须选择字段");
        }
        DimensionTableFieldPO field = fields.get(requested.toLowerCase(Locale.ROOT));
        if (field == null) {
            throw badRequest("字段不在当前模型表元数据中：" + requested);
        }
        return field.getFieldName();
    }

    private void validateTemplateFieldType(String templateCode, String fieldName,
                                           Map<String, DimensionTableFieldPO> fields) {
        if (!"COLUMN_REGEX_CHECK".equals(templateCode) && !"COLUMN_FRESHNESS_MINUTES".equals(templateCode)) {
            return;
        }
        DimensionTableFieldPO field = fieldName == null ? null : fields.get(fieldName.toLowerCase(Locale.ROOT));
        if (field == null || field.getDataType() == null) {
            throw badRequest("字段缺少数据类型元数据，无法校验该规则模板");
        }
        if ("COLUMN_REGEX_CHECK".equals(templateCode)
                && !REGEX_FIELD_TYPES.contains(field.getDataType())) {
            throw badRequest("正则表达式校验仅支持字符串类型字段，当前字段类型："
                    + field.getDataType().name());
        }
        if ("COLUMN_FRESHNESS_MINUTES".equals(templateCode)
                && !FRESHNESS_FIELD_TYPES.contains(field.getDataType())) {
            throw badRequest("数据新鲜度校验仅支持日期时间类型字段，当前字段类型："
                    + field.getDataType().name());
        }
    }

    private List<DataQualityParameters.Threshold> validateThresholds(DataQualityTemplateCatalog.Template template,
                                                                     List<DataQualityRuleRequest.Threshold> requested) {
        if (requested == null || requested.isEmpty()) {
            throw badRequest("至少需要配置一个阈值条件");
        }
        Set<DataQualityThresholdLevel> allowed = new LinkedHashSet<>(template.getThresholdLevels());
        Set<DataQualityThresholdLevel> seen = new LinkedHashSet<>();
        List<DataQualityParameters.Threshold> result = new ArrayList<>();
        for (DataQualityRuleRequest.Threshold item : requested) {
            if (item == null || item.getLevel() == null || item.getOperator() == null) {
                throw badRequest("阈值条件不能为空");
            }
            if (!allowed.contains(item.getLevel())) {
                throw badRequest("该规则模板不支持阈值等级：" + item.getLevel());
            }
            if (!seen.add(item.getLevel())) {
                throw badRequest("阈值等级重复：" + item.getLevel());
            }
            String value = StringUtils.trimToNull(item.getValue());
            if (value == null) {
                throw badRequest("阈值条件缺少比较值");
            }
            BigDecimal decimal;
            try {
                decimal = new BigDecimal(value);
            } catch (NumberFormatException exception) {
                throw badRequest("阈值比较值格式不正确：" + value);
            }
            DataQualityParameters.Threshold threshold = new DataQualityParameters.Threshold();
            threshold.setLevel(item.getLevel());
            threshold.setOperator(item.getOperator());
            threshold.setValue(DataQualityMetricEvaluator.format(decimal));
            result.add(threshold);
        }
        if (!seen.containsAll(allowed)) {
            throw badRequest("规则阈值等级不完整");
        }
        result.sort((left, right) -> Integer.compare(
                DataQualityMetricEvaluator.severityOrder(left.getLevel()),
                DataQualityMetricEvaluator.severityOrder(right.getLevel())));
        return result;
    }

    private Map<String, Object> validateParams(DataQualityTemplateCatalog.Template template,
                                               Map<String, Object> requested,
                                               List<DataQualityParameters.Threshold> thresholdResult) {
        Map<String, Object> source = requested == null ? new LinkedHashMap<>() : requested;
        Set<String> allowedKeys = new LinkedHashSet<>();
        for (DataQualityTemplateCatalog.Param param : template.getParams()) {
            allowedKeys.add(param.getKey());
        }
        for (String key : source.keySet()) {
            if (!allowedKeys.contains(key)) {
                throw badRequest("不支持的模板参数：" + key);
            }
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        BigDecimal min = null;
        BigDecimal max = null;
        for (DataQualityTemplateCatalog.Param param : template.getParams()) {
            Object raw = source.get(param.getKey());
            if (raw == null || StringUtils.isBlank(raw.toString())) {
                if (param.isRequired()) {
                    throw badRequest("缺少模板参数：" + param.getLabel());
                }
                continue;
            }
            switch (param.getType()) {
                case NUMBER: {
                    String text = StringUtils.trimToNull(raw.toString());
                    BigDecimal decimal;
                    try {
                        decimal = new BigDecimal(text);
                    } catch (NumberFormatException exception) {
                        throw badRequest(param.getLabel() + " 必须是数值");
                    }
                    normalized.put(param.getKey(), DataQualityMetricEvaluator.format(decimal));
                    if ("min".equals(param.getKey())) {
                        min = decimal;
                    } else if ("max".equals(param.getKey())) {
                        max = decimal;
                    }
                    break;
                }
                case ENUM_VALUES: {
                    List<String> values = normalizeEnumValues(raw);
                    if (values.isEmpty()) {
                        throw badRequest(param.getLabel() + " 至少需要一个值");
                    }
                    normalized.put(param.getKey(), values);
                    break;
                }
                case SQL:
                case TEXT:
                default:
                    normalized.put(param.getKey(), raw.toString().trim());
                    break;
            }
        }
        if ("COLUMN_RANGE_CHECK".equals(template.getCode()) && min != null && max != null
                && min.compareTo(max) > 0) {
            throw badRequest("数值范围最小值不能大于最大值");
        }
        return normalized;
    }

    private List<String> normalizeEnumValues(Object raw) {
        Set<String> values = new LinkedHashSet<>();
        if (raw instanceof Collection) {
            for (Object item : (Collection<?>) raw) {
                if (item != null && StringUtils.isNotBlank(item.toString())) {
                    values.add(item.toString().trim());
                }
            }
        } else if (raw != null) {
            for (String part : raw.toString().split("[,\\n，]")) {
                if (StringUtils.isNotBlank(part)) {
                    values.add(part.trim());
                }
            }
        }
        return new ArrayList<>(values);
    }

    private static ServiceException badRequest(String message) {
        return new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
