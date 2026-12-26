package io.yak.ops.service.dataquality.impl;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityMonitorCompareDatasetPO;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.DataSourceDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.dao.repository.quality.QualityMonitorCompareDatasetDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;
import io.yak.ops.service.dataquality.DataQualityMonitorExecutionService;

import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityMonitorExecutionServiceImpl extends BaseServiceImpl
        implements
            DataQualityMonitorExecutionService {

    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 300;
    private static final int BASELINE_QUERY_LIMIT = 50;
    private static final Pattern METRIC_NUMBER_PATTERN = Pattern.compile("^\\s*([+-]?\\d+(?:\\.\\d+)?)");

    private final QualityMonitorDao qualityMonitorDao;
    private final QualityRuleDao qualityRuleDao;
    private final QualityExecutionDao qualityExecutionDao;
    private final QualityRuleExecutionDao qualityRuleExecutionDao;
    private final QualityMonitorCompareDatasetDao qualityMonitorCompareDatasetDao;
    private final QualityMetadataDao qualityMetadataDao;
    private final DataSourceDao dataSourceDao;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public QualityExecutionPO prepareManualExecution(long projectCode, long monitorId, String operatorName,
                                                     LocalDate businessDate) {
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCodeForUpdate(monitorId, projectCode);
        if (monitor == null) {
            throw new IllegalArgumentException("质量监控不存在");
        }
        if (qualityExecutionDao.queryActiveByMonitorIdAndProjectCode(monitorId, projectCode) != null) {
            throw new IllegalStateException("该质量监控已有运行中的执行记录");
        }
        Date executionDate = Date.valueOf(businessDate == null ? LocalDate.now() : businessDate);
        return createExecution(monitor, projectCode, DataQualityTriggerType.MANUAL,
                executionDate, null, null, null, null, operatorName, false, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public QualityExecutionPO prepareWorkflowTaskExecution(long projectCode, long monitorId,
                                                           long workflowDefinitionCode, long taskCode,
                                                           Integer workflowInstanceId, Integer taskInstanceId,
                                                           java.util.Date businessDate, String operatorName) {
        QualityMonitorPO monitor = qualityMonitorDao.queryByIdAndProjectCodeForUpdate(monitorId, projectCode);
        if (monitor == null) {
            throw new IllegalArgumentException("质量监控不存在");
        }
        if (taskInstanceId != null) {
            QualityExecutionPO existing = qualityExecutionDao.queryByTaskInstanceIdAndProjectCode(
                    taskInstanceId, projectCode);
            if (existing != null && existing.getExecutionStatus() != null
                    && existing.getExecutionStatus().isActive()) {
                return existing;
            }
        }
        Date date = businessDate == null ? today() : Date.valueOf(toLocalDate(businessDate));
        return createExecution(monitor, projectCode, DataQualityTriggerType.WORKFLOW_TASK,
                date, workflowDefinitionCode, taskCode, workflowInstanceId, null, operatorName,
                Boolean.TRUE.equals(monitor.getBlockEnforcementEnabled()), taskInstanceId);
    }

    @Override
    public void markWorkflowInstance(long executionId, long projectCode, int workflowInstanceId) {
        qualityExecutionDao.updateWorkflowInstanceId(executionId, projectCode, workflowInstanceId,
                new java.util.Date());
    }

    @Override
    public void markTriggerFailed(long executionId, long projectCode, String errorMessage) {
        java.util.Date now = new java.util.Date();
        QualityExecutionPO execution = qualityExecutionDao.queryByIdAndProjectCode(executionId, projectCode);
        long duration = execution == null || execution.getQueuedAt() == null ? 0L
                : Math.max(0L, now.getTime() - execution.getQueuedAt().getTime());
        String message = StringUtils.isBlank(errorMessage) ? "Failed to trigger quality workflow"
                : truncate(errorMessage.trim(), 1000);
        qualityExecutionDao.markFailedIfUnlinked(executionId, projectCode, now, duration, message, now);
    }

    private QualityExecutionPO createExecution(QualityMonitorPO monitor, long projectCode,
                                               DataQualityTriggerType triggerType, Date businessDate,
                                               Long sourceWorkflowDefinitionCode, Long sourceTaskCode,
                                               Integer sourceWorkflowInstanceId, Integer sourceTaskInstanceId,
                                               String operatorName, boolean enforceBlocking,
                                               Integer taskInstanceId) {
        if (monitor.getWorkflowDefinitionCode() == null || monitor.getWorkflowDefinitionCode() <= 0) {
            throw new IllegalStateException("质量监控缺少执行工作流");
        }
        List<QualityRulePO> rules = qualityRuleDao.queryByMonitorId(projectCode, monitor.getId());
        List<QualityRulePO> enabledRules = new ArrayList<>();
        for (QualityRulePO rule : rules) {
            if (!Boolean.FALSE.equals(rule.getEnabled())) {
                enabledRules.add(rule);
            }
        }
        if (enabledRules.isEmpty()) {
            throw new IllegalStateException("质量监控没有启用的检查规则");
        }
        PublishedQualityTableRow published = qualityMetadataDao.queryPublishedTable(
                projectCode, monitor.getDimensionTableId());
        if (published == null) {
            throw new IllegalStateException("目标模型未发布或不存在");
        }
        DataSource dataSource = dataSourceDao.queryById(published.getDatasourceId());
        if (dataSource == null || dataSource.getProjectCode() != projectCode
                || dataSource.getType() == null) {
            throw new IllegalStateException("目标数据源不存在或不属于当前项目");
        }
        List<CompareDatasetSnapshot> compareDatasets = loadCompareDatasets(
                projectCode, monitor, published);
        validateCompareReferences(enabledRules, compareDatasets);
        java.util.Date now = new java.util.Date();
        String executionNo = generateExecutionNo();
        String snapshot = buildSnapshot(monitor, published, dataSource, enabledRules, compareDatasets,
                projectCode, executionNo, businessDate, enforceBlocking);

        QualityExecutionPO execution = new QualityExecutionPO();
        execution.setProjectCode(projectCode);
        execution.setExecutionNo(executionNo);
        execution.setMonitorId(monitor.getId());
        execution.setMonitorName(monitor.getMonitorName());
        execution.setDimensionTableId(published.getDimensionTableId());
        execution.setPublishId(published.getPublishId());
        execution.setDatasourceId(published.getDatasourceId());
        execution.setDatasourceName(published.getDatasourceName());
        execution.setDatabaseName(published.getDatabaseName());
        execution.setTableName(published.getTargetTable());
        execution.setTableCnName(published.getTableCnName());
        execution.setWhereClause(StringUtils.trimToNull(monitor.getWhereClause()));
        execution.setTableOwner(published.getTableOwner());
        execution.setMonitorOwner(monitor.getOwnerName());
        execution.setBusinessDate(businessDate);
        execution.setTriggerType(triggerType);
        execution.setSourceWorkflowDefinitionCode(sourceWorkflowDefinitionCode);
        execution.setSourceTaskCode(sourceTaskCode);
        execution.setSourceWorkflowInstanceId(sourceWorkflowInstanceId);
        execution.setSourceTaskInstanceId(sourceTaskInstanceId);
        execution.setTaskInstanceId(taskInstanceId);
        execution.setExecutionStatus(DataQualityExecutionStatus.WAITING);
        execution.setCheckResult(DataQualityCheckResult.RUNNING);
        execution.setTotalRules(enabledRules.size());
        execution.setPassedRules(0);
        execution.setOrangeRules(0);
        execution.setRedRules(0);
        execution.setCheckFailedRules(0);
        execution.setNotRunRules(0);
        execution.setIssueDisposition(DataQualityIssueDisposition.NONE);
        execution.setOperatorName(StringUtils.isBlank(operatorName) ? monitor.getOwnerName()
                : truncate(operatorName.trim(), 128));
        execution.setQueuedAt(now);
        execution.setTaskParamsSnapshot(snapshot);
        execution.setAlertGroupId(monitor.getAlertGroupId());
        execution.setCreateTime(now);
        execution.setUpdateTime(now);
        qualityExecutionDao.insert(execution);
        return execution;
    }

    private String buildSnapshot(QualityMonitorPO monitor, PublishedQualityTableRow published,
                                 DataSource dataSource, List<QualityRulePO> rules,
                                 List<CompareDatasetSnapshot> compareDatasets,
                                 long projectCode, String executionNo,
                                 java.util.Date businessDate, boolean enforceBlocking) {
        ObjectNode root = JSONUtils.createObjectNode();
        root.put("monitorId", monitor.getId());
        root.put("monitorName", monitor.getMonitorName());
        root.put("executionNo", executionNo);
        String businessDateText = businessDate == null ? null : toLocalDate(businessDate).toString();
        root.put("businessDate", businessDateText);
        root.put("dimensionTableId", published.getDimensionTableId());
        root.put("publishId", published.getPublishId());
        root.put("datasource", published.getDatasourceId());
        root.put("datasourceName", published.getDatasourceName());
        root.put("type", dataSource.getType().name());
        root.put("database", published.getDatabaseName());
        root.put("table", published.getTargetTable());
        root.put("tableCnName", published.getTableCnName());
        root.put("whereClause", StringUtils.trimToNull(monitor.getWhereClause()));
        root.put("owner", monitor.getOwnerName());
        root.put("queryTimeoutSeconds", DEFAULT_QUERY_TIMEOUT_SECONDS);
        root.put("enforceBlocking", enforceBlocking);
        root.set("blockPolicy", parseStringArray(monitor.getBlockPolicyJson()));
        root.set("alertPolicy", parseStringArray(monitor.getAlertPolicyJson()));
        ArrayNode compareNodes = JSONUtils.createArrayNode();
        for (CompareDatasetSnapshot compareDataset : compareDatasets) {
            ObjectNode compareNode = JSONUtils.createObjectNode();
            compareNode.put("compareName", compareDataset.getCompareName());
            compareNode.put("dimensionTableId", compareDataset.getDimensionTableId());
            compareNode.put("publishId", compareDataset.getPublishId());
            compareNode.put("database", compareDataset.getDatabase());
            compareNode.put("table", compareDataset.getTable());
            compareNode.put("filterCondition", compareDataset.getFilterCondition());
            compareNodes.add(compareNode);
        }
        root.set("compareDatasets", compareNodes);
        ArrayNode ruleNodes = JSONUtils.createArrayNode();
        for (QualityRulePO rule : rules) {
            ObjectNode ruleNode = JSONUtils.createObjectNode();
            ruleNode.put("ruleId", rule.getId());
            ruleNode.put("ruleName", rule.getRuleName());
            ruleNode.put("templateCode", rule.getTemplateCode());
            ruleNode.put("templateName", rule.getTemplateName());
            ruleNode.put("ruleScope", rule.getRuleScope() == null ? null : rule.getRuleScope().name());
            ruleNode.put("qualityDimension",
                    rule.getQualityDimension() == null ? null : rule.getQualityDimension().name());
            ruleNode.put("severity", rule.getSeverity() == null ? null : rule.getSeverity().name());
            String compareMode = rule.getCompareMode() == null ? "FIXED" : rule.getCompareMode().name();
            int baselineDays = rule.getBaselineDays() == null ? 1 : rule.getBaselineDays();
            ruleNode.put("compareMode", compareMode);
            ruleNode.put("baselineDays", baselineDays);
            if (("PERIOD_DIFF".equals(compareMode) || "PERIOD_RATIO".equals(compareMode))
                    && businessDate != null) {
                LocalDate baselineDate = toLocalDate(businessDate).minusDays(baselineDays);
                ruleNode.put("baselineDate", baselineDate.toString());
                BigDecimal baseline = resolveBaselineValue(projectCode, rule.getId(), baselineDate);
                if (baseline == null) {
                    ruleNode.put("baselineMissing", true);
                } else {
                    ruleNode.put("baselineMissing", false);
                    ruleNode.put("baselineValue", formatDecimal(baseline));
                }
            }
            ruleNode.put("fieldName", rule.getFieldName());
            ruleNode.put("owner", rule.getOwnerName());
            JsonNode thresholds = parseJson(rule.getThresholdsJson());
            ruleNode.set("thresholds", thresholds == null ? JSONUtils.createArrayNode() : thresholds);
            JsonNode params = parseJson(rule.getParamsJson());
            ruleNode.set("params", params == null ? JSONUtils.createObjectNode() : params);
            ruleNode.put("thresholdSummary", rule.getThresholdSummary());
            ruleNode.put("enabled", true);
            ruleNodes.add(ruleNode);
        }
        root.set("rules", ruleNodes);
        return JSONUtils.toJsonString(root);
    }

    private List<CompareDatasetSnapshot> loadCompareDatasets(
            long projectCode, QualityMonitorPO monitor, PublishedQualityTableRow targetPublished) {
        List<CompareDatasetSnapshot> result = new ArrayList<>();
        for (QualityMonitorCompareDatasetPO stored : qualityMonitorCompareDatasetDao
                .queryByMonitorId(projectCode, monitor.getId())) {
            PublishedQualityTableRow comparePublished = qualityMetadataDao.queryPublishedTable(
                    projectCode, stored.getDimensionTableId());
            if (comparePublished == null) {
                throw new IllegalStateException("对比数据集模型未发布或不存在：" + stored.getCompareName());
            }
            if (!java.util.Objects.equals(comparePublished.getDatasourceId(),
                    targetPublished.getDatasourceId())) {
                throw new IllegalStateException("对比数据集模型与目标模型数据源不一致：" + stored.getCompareName());
            }
            CompareDatasetSnapshot dataset = new CompareDatasetSnapshot();
            dataset.setCompareName(stored.getCompareName());
            dataset.setDimensionTableId(comparePublished.getDimensionTableId());
            dataset.setPublishId(comparePublished.getPublishId());
            dataset.setDatabase(comparePublished.getDatabaseName());
            dataset.setTable(comparePublished.getTargetTable());
            dataset.setFilterCondition(StringUtils.trimToNull(stored.getFilterCondition()));
            result.add(dataset);
        }
        return result;
    }

    private static void validateCompareReferences(List<QualityRulePO> rules,
                                                  List<CompareDatasetSnapshot> compareDatasets) {
        Map<String, String> names = new LinkedHashMap<>();
        for (CompareDatasetSnapshot dataset : compareDatasets) {
            names.put(dataset.getCompareName().toLowerCase(java.util.Locale.ROOT), dataset.getCompareName());
        }
        for (QualityRulePO rule : rules) {
            if (!"TABLE_ROW_COUNT_COMPARE_DIFF".equals(rule.getTemplateCode())
                    && !"TABLE_ROW_COUNT_COMPARE_RATIO".equals(rule.getTemplateCode())) {
                continue;
            }
            String compareName = extractCompareDatasetName(rule.getParamsJson());
            if (compareName == null || !names.containsKey(compareName.toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalStateException("规则「" + rule.getRuleName() + "」引用的对比数据集不存在或未配置："
                        + (compareName == null ? "" : compareName));
            }
        }
    }

    private static String extractCompareDatasetName(String paramsJson) {
        if (StringUtils.isBlank(paramsJson)) {
            return null;
        }
        try {
            JsonNode root = JSONUtils.parseObject(paramsJson);
            if (root == null || !root.hasNonNull("compareDatasetName")) {
                return null;
            }
            return StringUtils.trimToNull(root.get("compareDatasetName").asText());
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private BigDecimal resolveBaselineValue(long projectCode, Long ruleId, LocalDate baselineDate) {
        if (ruleId == null) {
            return null;
        }
        List<String> values = qualityRuleExecutionDao.queryRecentMetricValues(
                projectCode, ruleId, Date.valueOf(baselineDate), BASELINE_QUERY_LIMIT);
        for (String value : values) {
            BigDecimal parsed = parseMetricNumber(value);
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }

    private static BigDecimal parseMetricNumber(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        Matcher matcher = METRIC_NUMBER_PATTERN.matcher(value.trim());
        if (!matcher.find()) {
            return null;
        }
        try {
            return new BigDecimal(matcher.group(1));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private ArrayNode parseStringArray(String json) {
        ArrayNode result = JSONUtils.createArrayNode();
        JsonNode node = parseJson(json);
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                if (item != null && item.isTextual()) {
                    result.add(item.asText());
                }
            }
        }
        return result;
    }

    private JsonNode parseJson(String json) {
        if (StringUtils.isBlank(json)) {
            return null;
        }
        try {
            return json.trim().startsWith("[") ? JSONUtils.parseArray(json) : JSONUtils.parseObject(json);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Date today() {
        return Date.valueOf(LocalDate.now(ZoneId.systemDefault()));
    }

    private static LocalDate toLocalDate(java.util.Date date) {
        if (date instanceof java.sql.Date) {
            return ((java.sql.Date) date).toLocalDate();
        }
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String generateExecutionNo() {
        return "dq-" + System.currentTimeMillis() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String formatDecimal(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        if (normalized.scale() < 0) {
            normalized = normalized.setScale(0);
        }
        return normalized.toPlainString();
    }

    private static final class CompareDatasetSnapshot {

        private String compareName;
        private String dimensionTableId;
        private String publishId;
        private String database;
        private String table;
        private String filterCondition;

        public String getCompareName() {
            return compareName;
        }

        public void setCompareName(String compareName) {
            this.compareName = compareName;
        }

        public String getDimensionTableId() {
            return dimensionTableId;
        }

        public void setDimensionTableId(String dimensionTableId) {
            this.dimensionTableId = dimensionTableId;
        }

        public String getPublishId() {
            return publishId;
        }

        public void setPublishId(String publishId) {
            this.publishId = publishId;
        }

        public String getDatabase() {
            return database;
        }

        public void setDatabase(String database) {
            this.database = database;
        }

        public String getTable() {
            return table;
        }

        public void setTable(String table) {
            this.table = table;
        }

        public String getFilterCondition() {
            return filterCondition;
        }

        public void setFilterCondition(String filterCondition) {
            this.filterCondition = filterCondition;
        }
    }
}
