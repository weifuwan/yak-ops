package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityExecutionService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityIssueHandlingVO;
import io.yak.ops.api.vo.DataQualityOverviewVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.api.vo.DataQualityRunRecordVO;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.model.QualityConfigGapRow;
import io.yak.ops.dao.model.QualityConfigSummaryRow;
import io.yak.ops.dao.model.QualityDimensionStatRow;
import io.yak.ops.dao.model.QualityExecutionTrendRow;
import io.yak.ops.dao.model.QualityOverviewSummaryRow;
import io.yak.ops.dao.model.QualityProblemOwnerRow;
import io.yak.ops.dao.model.QualityProblemRuleRow;
import io.yak.ops.dao.model.QualityProblemTableRow;
import io.yak.ops.dao.model.QualityRuleExecutionRow;
import io.yak.ops.dao.model.QualityTrendRow;
import io.yak.ops.dao.repository.quality.QualityAnalyticsDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityIssueHandlingDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorTagDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;

import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityExecutionServiceImpl implements DataQualityExecutionService {

    private final ProjectService projectService;
    private final QualityExecutionDao qualityExecutionDao;
    private final QualityRuleExecutionDao qualityRuleExecutionDao;
    private final QualityIssueHandlingDao qualityIssueHandlingDao;
    private final QualityMonitorDao qualityMonitorDao;
    private final QualityMonitorTagDao qualityMonitorTagDao;
    private final QualityRuleDao qualityRuleDao;
    private final QualityRuleTagDao qualityRuleTagDao;
    private final QualityTagDao qualityTagDao;
    private final QualityAnalyticsDao qualityAnalyticsDao;
    private final DataQualityRuleSupport ruleSupport;

    private static final int ANALYTICS_TOP_LIMIT = 10;

    @Override
    public PageInfo<DataQualityExecutionVO> listExecutions(User user, long projectCode, int pageNo, int pageSize,
                                                           Long monitorId, String dimensionTableId,
                                                           Integer datasourceId, String keyword,
                                                           DataQualityExecutionStatus executionStatus,
                                                           DataQualityCheckResult checkResult,
                                                           DataQualityTriggerType triggerType,
                                                           Boolean hasUnhandledIssue, Long tagId,
                                                           LocalDateTime startTime, LocalDateTime endTime) {
        authorizeRead(user, projectCode);
        IPage<QualityExecutionPO> page = qualityExecutionDao.queryPage(
                new Page<QualityExecutionPO>(pageNo, pageSize), projectCode, monitorId,
                StringUtils.trimToNull(dimensionTableId), datasourceId, like(keyword),
                triggerType, checkResult, executionStatus, hasUnhandledIssue, tagId,
                toDate(startTime), toDate(endTime));
        List<DataQualityExecutionVO> rows = new ArrayList<>(page.getRecords().size());
        List<Long> executionIds = new ArrayList<>(page.getRecords().size());
        for (QualityExecutionPO execution : page.getRecords()) {
            executionIds.add(execution.getId());
        }
        Map<Long, Integer> unhandledCounts = qualityRuleExecutionDao.countUnhandledByExecutionIds(
                projectCode, executionIds);
        List<Long> monitorIds = new ArrayList<>();
        for (QualityExecutionPO execution : page.getRecords()) {
            if (execution.getMonitorId() != null) {
                monitorIds.add(execution.getMonitorId());
            }
        }
        Map<Long, List<DataQualityTagVO>> monitorTags = new LinkedHashMap<>();
        if (!monitorIds.isEmpty()) {
            monitorTags = loadTagMapByMonitors(projectCode, monitorIds, loadProjectTags(projectCode));
        }
        for (QualityExecutionPO execution : page.getRecords()) {
            DataQualityExecutionVO vo = toExecutionVO(execution);
            vo.setUnhandledRules(unhandledCounts.getOrDefault(execution.getId(), 0));
            vo.setTags(monitorTags.getOrDefault(execution.getMonitorId(), new ArrayList<>()));
            rows.add(vo);
        }
        PageInfo<DataQualityExecutionVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataQualityExecutionVO getExecution(User user, long projectCode, String executionNo) {
        authorizeRead(user, projectCode);
        QualityExecutionPO execution = qualityExecutionDao.queryByExecutionNoAndProjectCode(
                executionNo, projectCode);
        if (execution == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        DataQualityExecutionVO result = toExecutionVO(execution);
        if (execution.getMonitorId() != null) {
            result.setTags(loadTagMapByMonitors(projectCode,
                    Collections.singletonList(execution.getMonitorId()), loadProjectTags(projectCode))
                    .getOrDefault(execution.getMonitorId(), new ArrayList<>()));
        }
        Map<Long, List<QualityIssueHandlingPO>> handlingByRuleId = new HashMap<>();
        for (QualityIssueHandlingPO handling : qualityIssueHandlingDao.queryByExecutionId(
                projectCode, execution.getId())) {
            handlingByRuleId.computeIfAbsent(handling.getRuleExecutionId(), key -> new ArrayList<>()).add(handling);
        }
        List<DataQualityRuleExecutionVO> rules = new ArrayList<>();
        int unhandled = 0;
        for (QualityRuleExecutionPO row : qualityRuleExecutionDao.queryByExecutionId(execution.getId())) {
            DataQualityRuleExecutionVO vo = ruleSupport.toRuleExecutionVO(row);
            List<QualityIssueHandlingPO> handlingRows = handlingByRuleId.getOrDefault(row.getId(),
                    new ArrayList<>());
            List<DataQualityIssueHandlingVO> handlingVOs = new ArrayList<>();
            for (QualityIssueHandlingPO handling : handlingRows) {
                handlingVOs.add(ruleSupport.toHandlingVO(handling));
            }
            vo.setHandlingCount(handlingVOs.size());
            vo.setHandlingRecords(handlingVOs);
            if (row.getHandleStatus() == DataQualityHandleStatus.UNHANDLED) {
                unhandled++;
            }
            rules.add(vo);
        }
        result.setRules(rules);
        result.setUnhandledRules(unhandled);
        return result;
    }

    @Override
    public PageInfo<DataQualityRunRecordVO> listRuleExecutions(User user, long projectCode, int pageNo,
                                                               int pageSize, Long ruleId, Long monitorId,
                                                               String dimensionTableId, Integer datasourceId,
                                                               String ruleKeyword, String tableKeyword,
                                                               String templateCode,
                                                               DataQualityQualityDimension qualityDimension,
                                                               DataQualityCheckResult checkResult,
                                                               DataQualityIssueDisposition issueDisposition,
                                                               DataQualityHandleStatus handleStatus,
                                                               Boolean problemOnly, DataQualitySeverity severity,
                                                               DataQualityRuleScope ruleScope, Long tagId,
                                                               LocalDateTime startTime, LocalDateTime endTime) {
        authorizeRead(user, projectCode);
        return queryRuleExecutions(projectCode, pageNo, pageSize, ruleId, monitorId, dimensionTableId,
                datasourceId, ruleKeyword, tableKeyword, templateCode, qualityDimension, checkResult,
                issueDisposition, handleStatus, problemOnly, severity, ruleScope, tagId, startTime, endTime);
    }

    @Override
    public PageInfo<DataQualityRunRecordVO> getRuleHistory(User user, long projectCode, long ruleId,
                                                           int pageNo, int pageSize, LocalDateTime startTime,
                                                           LocalDateTime endTime) {
        authorizeRead(user, projectCode);
        return queryRuleExecutions(projectCode, pageNo, pageSize, ruleId, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, startTime, endTime);
    }

    private PageInfo<DataQualityRunRecordVO> queryRuleExecutions(long projectCode, int pageNo, int pageSize,
                                                                 Long ruleId, Long monitorId,
                                                                 String dimensionTableId, Integer datasourceId,
                                                                 String ruleKeyword, String tableKeyword,
                                                                 String templateCode,
                                                                 DataQualityQualityDimension qualityDimension,
                                                                 DataQualityCheckResult checkResult,
                                                                 DataQualityIssueDisposition issueDisposition,
                                                                 DataQualityHandleStatus handleStatus,
                                                                 Boolean problemOnly, DataQualitySeverity severity,
                                                                 DataQualityRuleScope ruleScope, Long tagId,
                                                                 LocalDateTime startTime, LocalDateTime endTime) {
        String keywordLike = like(ruleKeyword);
        Long keywordId = null;
        String keywordText = StringUtils.trimToNull(ruleKeyword);
        if (keywordText != null) {
            try {
                keywordId = Long.valueOf(keywordText);
            } catch (NumberFormatException ignored) {
                keywordId = null;
            }
        }
        IPage<QualityRuleExecutionRow> page = qualityRuleExecutionDao.queryRuleExecutionPage(
                new Page<QualityRuleExecutionRow>(pageNo, pageSize), projectCode, ruleId, monitorId,
                StringUtils.trimToNull(dimensionTableId), datasourceId, keywordLike, keywordId,
                like(tableKeyword), StringUtils.trimToNull(templateCode),
                qualityDimension == null ? null : qualityDimension.name(),
                checkResult == null ? null : checkResult.name(),
                issueDisposition == null ? null : issueDisposition.name(),
                handleStatus == null ? null : handleStatus.name(),
                problemOnly,
                severity == null ? null : severity.name(),
                ruleScope == null ? null : ruleScope.name(), tagId,
                toDate(startTime), toDate(endTime));
        List<Long> ruleIds = new ArrayList<>();
        List<Long> monitorIds = new ArrayList<>();
        for (QualityRuleExecutionRow row : page.getRecords()) {
            if (row.getRuleId() != null) {
                ruleIds.add(row.getRuleId());
            }
            if (row.getMonitorId() != null) {
                monitorIds.add(row.getMonitorId());
            }
        }
        Map<Long, List<DataQualityTagVO>> ruleTags = new LinkedHashMap<>();
        Map<Long, List<DataQualityTagVO>> monitorTags = new LinkedHashMap<>();
        if (!ruleIds.isEmpty() || !monitorIds.isEmpty()) {
            Map<Long, QualityTagPO> projectTags = loadProjectTags(projectCode);
            ruleTags = loadTagMapByRules(projectCode, ruleIds, projectTags);
            monitorTags = loadTagMapByMonitors(projectCode, monitorIds, projectTags);
        }
        List<DataQualityRunRecordVO> rows = new ArrayList<>(page.getRecords().size());
        for (QualityRuleExecutionRow row : page.getRecords()) {
            DataQualityRunRecordVO vo = ruleSupport.toRunRecordVO(row);
            Map<Long, DataQualityTagVO> combined = new LinkedHashMap<>();
            for (DataQualityTagVO tag : ruleTags.getOrDefault(row.getRuleId(), new ArrayList<>())) {
                combined.put(tag.getId(), tag);
            }
            for (DataQualityTagVO tag : monitorTags.getOrDefault(row.getMonitorId(), new ArrayList<>())) {
                combined.put(tag.getId(), tag);
            }
            vo.setTags(new ArrayList<>(combined.values()));
            rows.add(vo);
        }
        PageInfo<DataQualityRunRecordVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataQualityOverviewVO getOverview(User user, long projectCode, Integer datasourceId,
                                             LocalDate startDate, LocalDate endDate, String dimensionTableId) {
        authorizeRead(user, projectCode);
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(6) : startDate;
        if (start.isAfter(end)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "开始日期不能晚于结束日期");
        }
        String normalizedDimensionTableId = StringUtils.trimToNull(dimensionTableId);
        DataQualityOverviewVO overview = new DataQualityOverviewVO();
        overview.setRuleCount(qualityRuleDao.countByProjectCode(projectCode));
        overview.setEnabledRuleCount(qualityRuleDao.countByProjectCodeAndEnabled(projectCode, true));
        overview.setMonitorCount(qualityMonitorDao.countByProjectCode(projectCode));
        overview.setExecutionCount(qualityExecutionDao.countByProjectCode(projectCode));
        overview.setActiveExecutionCount(
                qualityExecutionDao.countByProjectCodeAndExecutionStatus(
                        projectCode, DataQualityExecutionStatus.WAITING)
                        + qualityExecutionDao.countByProjectCodeAndExecutionStatus(
                                projectCode, DataQualityExecutionStatus.RUNNING));
        overview.setPassedExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.PASSED));
        overview.setOrangeExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.ORANGE));
        overview.setRedExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.RED));
        overview.setCheckFailedExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.CHECK_FAILED));

        QualityOverviewSummaryRow summary = qualityAnalyticsDao.queryOverviewSummary(
                projectCode, datasourceId, normalizedDimensionTableId, start, end);
        long checkedTables = summary == null ? 0L : longValue(summary.getCheckedTableCount());
        long problemTables = summary == null ? 0L : longValue(summary.getProblemTableCount());
        overview.setCheckedTableCount(checkedTables);
        overview.setProblemTableCount(problemTables);
        overview.setStrongProblemTableCount(summary == null ? 0L : longValue(summary.getStrongProblemTableCount()));
        overview.setWeakProblemTableCount(summary == null ? 0L : longValue(summary.getWeakProblemTableCount()));
        overview.setPassRate(ratio(Math.max(0L, checkedTables - problemTables), checkedTables));
        overview.setDetectedRuleCount(summary == null ? 0L : longValue(summary.getDetectedRuleCount()));
        overview.setPassedRuleCount(summary == null ? 0L : longValue(summary.getPassedRuleCount()));
        overview.setOrangeRuleCount(summary == null ? 0L : longValue(summary.getOrangeRuleCount()));
        overview.setRedRuleCount(summary == null ? 0L : longValue(summary.getRedRuleCount()));
        overview.setCheckFailedRuleCount(summary == null ? 0L : longValue(summary.getCheckFailedRuleCount()));
        overview.setStrongRedRuleCount(summary == null ? 0L : longValue(summary.getStrongRedRuleCount()));
        overview.setStrongOrangeRuleCount(summary == null ? 0L : longValue(summary.getStrongOrangeRuleCount()));
        overview.setStrongCheckFailedRuleCount(
                summary == null ? 0L : longValue(summary.getStrongCheckFailedRuleCount()));
        overview.setWeakRedRuleCount(summary == null ? 0L : longValue(summary.getWeakRedRuleCount()));
        overview.setWeakOrangeRuleCount(summary == null ? 0L : longValue(summary.getWeakOrangeRuleCount()));
        overview.setWeakCheckFailedRuleCount(
                summary == null ? 0L : longValue(summary.getWeakCheckFailedRuleCount()));
        overview.setStrongProblemCount(overview.getStrongRedRuleCount()
                + overview.getStrongOrangeRuleCount() + overview.getStrongCheckFailedRuleCount());
        overview.setWeakProblemCount(overview.getWeakRedRuleCount()
                + overview.getWeakOrangeRuleCount() + overview.getWeakCheckFailedRuleCount());

        for (QualityDimensionStatRow row : qualityAnalyticsDao.queryDimensionStats(
                projectCode, datasourceId, normalizedDimensionTableId, start, end)) {
            DataQualityOverviewVO.DimensionStat stat = new DataQualityOverviewVO.DimensionStat();
            DataQualityQualityDimension dimension = DataQualityQualityDimension.fromCode(
                    row.getQualityDimension());
            stat.setQualityDimension(row.getQualityDimension());
            stat.setQualityDimensionLabel(dimension == null ? row.getQualityDimension() : dimension.getLabel());
            stat.setDetectedCount(longValue(row.getDetectedCount()));
            stat.setPassedCount(longValue(row.getPassedCount()));
            stat.setProblemCount(longValue(row.getProblemCount()));
            stat.setPassRate(ratio(longValue(row.getPassedCount()), longValue(row.getDetectedCount())));
            overview.getDimensions().add(stat);
        }
        if (normalizedDimensionTableId != null) {
            for (QualityDimensionStatRow row : qualityAnalyticsDao.queryFieldStats(
                    projectCode, datasourceId, normalizedDimensionTableId, start, end)) {
                DataQualityOverviewVO.FieldStat field = new DataQualityOverviewVO.FieldStat();
                field.setFieldName(row.getFieldName());
                field.setQualityDimension(row.getQualityDimension());
                field.setDetectedCount(longValue(row.getDetectedCount()));
                field.setPassedCount(longValue(row.getPassedCount()));
                overview.getFieldStats().add(field);
            }
            for (QualityTrendRow row : qualityAnalyticsDao.queryDimensionTrend(
                    projectCode, datasourceId, normalizedDimensionTableId, end.minusDays(6), end)) {
                DataQualityOverviewVO.DimensionTrendPoint point = new DataQualityOverviewVO.DimensionTrendPoint();
                point.setQualityDimension(row.getQualityDimension());
                point.setBusinessDate(formatBusinessDate(row.getBusinessDate()));
                point.setTotalCount(longValue(row.getTotalCount()));
                point.setPassedCount(longValue(row.getPassedCount()));
                overview.getDimensionTrend().add(point);
            }
        }
        for (QualityExecutionTrendRow row : qualityAnalyticsDao.queryExecutionTrendStats(
                projectCode, datasourceId, normalizedDimensionTableId, start, end)) {
            DataQualityOverviewVO.ExecutionTrendPoint point = new DataQualityOverviewVO.ExecutionTrendPoint();
            point.setBusinessDate(formatBusinessDate(row.getBusinessDate()));
            point.setExecutionStatus(row.getExecutionStatus());
            point.setExecutionCount(longValue(row.getExecutionCount()));
            overview.getExecutionTrend().add(point);
        }
        for (QualityTrendRow row : qualityAnalyticsDao.queryTrendStats(
                projectCode, datasourceId, normalizedDimensionTableId, start, end)) {
            DataQualityOverviewVO.TrendPoint point = new DataQualityOverviewVO.TrendPoint();
            point.setBusinessDate(formatBusinessDate(row.getBusinessDate()));
            point.setTotalCount(longValue(row.getTotalCount()));
            point.setPassedCount(longValue(row.getPassedCount()));
            point.setOrangeCount(longValue(row.getOrangeCount()));
            point.setRedCount(longValue(row.getRedCount()));
            point.setCheckFailedCount(longValue(row.getCheckFailedCount()));
            overview.getTrend().add(point);
        }
        for (QualityProblemTableRow row : qualityAnalyticsDao.queryTopProblemTables(
                projectCode, datasourceId, normalizedDimensionTableId, start, end, ANALYTICS_TOP_LIMIT)) {
            DataQualityOverviewVO.TopProblemTable item = new DataQualityOverviewVO.TopProblemTable();
            item.setDimensionTableId(row.getDimensionTableId());
            item.setTableName(row.getTableName());
            item.setTableCnName(row.getTableCnName());
            item.setDatasourceName(row.getDatasourceName());
            item.setDatabaseName(row.getDatabaseName());
            item.setProblemRuleCount(longValue(row.getProblemRuleCount()));
            item.setStrongProblemRuleCount(longValue(row.getStrongProblemRuleCount()));
            overview.getTopProblemTables().add(item);
        }
        for (QualityProblemOwnerRow row : qualityAnalyticsDao.queryTopProblemOwners(
                projectCode, datasourceId, normalizedDimensionTableId, start, end, ANALYTICS_TOP_LIMIT)) {
            DataQualityOverviewVO.TopProblemOwner item = new DataQualityOverviewVO.TopProblemOwner();
            item.setOwnerName(row.getOwnerName());
            item.setProblemRuleCount(longValue(row.getProblemRuleCount()));
            item.setBlockRuleCount(longValue(row.getBlockRuleCount()));
            item.setCheckedRuleCount(longValue(row.getCheckedRuleCount()));
            item.setProblemTableCount(longValue(row.getProblemTableCount()));
            overview.getTopProblemOwners().add(item);
        }
        for (QualityProblemRuleRow row : qualityAnalyticsDao.queryProblemRules(
                projectCode, datasourceId, normalizedDimensionTableId, start, end, ANALYTICS_TOP_LIMIT)) {
            DataQualityOverviewVO.ProblemRule item = new DataQualityOverviewVO.ProblemRule();
            item.setRuleId(row.getRuleId());
            item.setRuleName(row.getRuleName());
            item.setTemplateName(row.getTemplateName());
            item.setRuleScope(row.getRuleScope());
            item.setQualityDimension(row.getQualityDimension());
            item.setQualityDimensionLabel(row.getQualityDimension() == null ? null
                    : row.getQualityDimension().getLabel());
            item.setSeverity(row.getSeverity());
            item.setFieldName(row.getFieldName());
            item.setOwnerName(row.getOwnerName());
            item.setCheckResult(row.getCheckResult());
            item.setMetricValue(row.getMetricValue());
            item.setResultMessage(row.getResultMessage());
            item.setBusinessDate(formatBusinessDate(row.getBusinessDate()));
            overview.getProblemRules().add(item);
        }

        QualityConfigSummaryRow config = qualityAnalyticsDao.queryConfigSummary(projectCode, datasourceId);
        long publishedTables = config == null ? 0L : longValue(config.getPublishedTableCount());
        long configuredTables = config == null ? 0L : longValue(config.getConfiguredTableCount());
        overview.setPublishedTableCount(publishedTables);
        overview.setConfiguredTableCount(configuredTables);
        overview.setEnabledRuleTableCount(config == null ? 0L : longValue(config.getEnabledRuleTableCount()));
        overview.setUnconfiguredTableCount(Math.max(0L, publishedTables - configuredTables));
        overview.setUnenabledRuleTableCount(config == null ? 0L : longValue(config.getUnenabledRuleTableCount()));
        overview.setMonitorMissingTableCount(
                config == null ? 0L : longValue(config.getMonitorMissingTableCount()));
        overview.setAlertMissingMonitorCount(
                longValue(qualityAnalyticsDao.countAlertMissingMonitors(projectCode, datasourceId)));
        for (QualityConfigGapRow row : qualityAnalyticsDao.queryConfigGapTables(
                projectCode, datasourceId, ANALYTICS_TOP_LIMIT)) {
            DataQualityOverviewVO.ConfigGap gap = new DataQualityOverviewVO.ConfigGap();
            gap.setDimensionTableId(row.getDimensionTableId());
            gap.setTableName(row.getTableName());
            gap.setTableCnName(row.getTableCnName());
            gap.setTableOwner(row.getTableOwner());
            gap.setDatasourceId(row.getDatasourceId());
            gap.setDatasourceName(row.getDatasourceName());
            gap.setDatabaseName(row.getDatabaseName());
            gap.setRuleCount(longValue(row.getRuleCount()));
            gap.setEnabledRuleCount(longValue(row.getEnabledRuleCount()));
            gap.setMonitorMissing(row.getMonitorMissing() != null && row.getMonitorMissing() == 1);
            gap.setAlertMissingMonitorCount(longValue(row.getAlertMissingMonitorCount()));
            overview.getConfigGaps().add(gap);
        }

        List<QualityExecutionPO> recent = qualityExecutionDao.queryRecentByProjectCode(projectCode, 30,
                datasourceId, normalizedDimensionTableId, start, end);
        List<DataQualityExecutionVO> recentExecutions = new ArrayList<>();
        List<DataQualityExecutionVO> recentProblems = new ArrayList<>();
        for (QualityExecutionPO execution : recent) {
            DataQualityExecutionVO vo = toExecutionVO(execution);
            if (recentExecutions.size() < 10) {
                recentExecutions.add(vo);
            }
            if (execution.getCheckResult() != null && execution.getCheckResult().isProblem()
                    && recentProblems.size() < 5) {
                recentProblems.add(vo);
            }
        }
        overview.setRecentExecutions(recentExecutions);
        overview.setRecentProblems(recentProblems);
        return overview;
    }

    private Map<Long, List<DataQualityTagVO>> loadTagMapByRules(long projectCode, List<Long> ruleIds,
                                                                Map<Long, QualityTagPO> tagsById) {
        Map<Long, List<DataQualityTagVO>> result = new LinkedHashMap<>();
        if (ruleIds == null || ruleIds.isEmpty()) {
            return result;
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

    private Map<Long, List<DataQualityTagVO>> loadTagMapByMonitors(long projectCode, List<Long> monitorIds,
                                                                   Map<Long, QualityTagPO> tagsById) {
        Map<Long, List<DataQualityTagVO>> result = new LinkedHashMap<>();
        if (monitorIds == null || monitorIds.isEmpty()) {
            return result;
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

    private Map<Long, QualityTagPO> loadProjectTags(long projectCode) {
        Map<Long, QualityTagPO> tagsById = new LinkedHashMap<>();
        for (QualityTagPO tag : qualityTagDao.queryByProjectCode(projectCode)) {
            tagsById.put(tag.getId(), tag);
        }
        return tagsById;
    }

    private static long longValue(Long value) {
        return value == null ? 0L : value;
    }

    private static BigDecimal ratio(long numerator, long denominator) {
        if (denominator <= 0L) {
            return null;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 4, RoundingMode.HALF_UP);
    }

    private static String formatBusinessDate(Date value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().toString();
        }
        return new java.sql.Date(value.getTime()).toLocalDate().toString();
    }

    public static DataQualityExecutionVO toExecutionVO(QualityExecutionPO execution) {
        if (execution == null) {
            return null;
        }
        DataQualityExecutionVO vo = new DataQualityExecutionVO();
        vo.setId(execution.getId());
        vo.setExecutionNo(execution.getExecutionNo());
        vo.setMonitorId(execution.getMonitorId());
        vo.setMonitorName(execution.getMonitorName());
        vo.setDimensionTableId(execution.getDimensionTableId());
        vo.setPublishId(execution.getPublishId());
        vo.setDatasourceId(execution.getDatasourceId());
        vo.setDatasourceName(execution.getDatasourceName());
        vo.setDatabaseName(execution.getDatabaseName());
        vo.setTableName(execution.getTableName());
        vo.setTableCnName(execution.getTableCnName());
        vo.setWhereClause(execution.getWhereClause());
        vo.setTableOwner(execution.getTableOwner());
        vo.setMonitorOwner(execution.getMonitorOwner());
        vo.setBusinessDate(execution.getBusinessDate());
        vo.setTriggerType(execution.getTriggerType());
        vo.setSourceWorkflowDefinitionCode(execution.getSourceWorkflowDefinitionCode());
        vo.setSourceTaskCode(execution.getSourceTaskCode());
        vo.setSourceWorkflowInstanceId(execution.getSourceWorkflowInstanceId());
        vo.setSourceTaskInstanceId(execution.getSourceTaskInstanceId());
        vo.setTaskInstanceId(execution.getTaskInstanceId());
        vo.setWorkflowInstanceId(execution.getWorkflowInstanceId());
        vo.setExecutionStatus(execution.getExecutionStatus());
        vo.setCheckResult(execution.getCheckResult());
        vo.setTotalRules(execution.getTotalRules());
        vo.setPassedRules(execution.getPassedRules());
        vo.setOrangeRules(execution.getOrangeRules());
        vo.setRedRules(execution.getRedRules());
        vo.setCheckFailedRules(execution.getCheckFailedRules());
        vo.setNotRunRules(execution.getNotRunRules());
        vo.setIssueDisposition(execution.getIssueDisposition());
        vo.setOperatorName(execution.getOperatorName());
        vo.setQueuedAt(execution.getQueuedAt());
        vo.setStartedAt(execution.getStartedAt());
        vo.setFinishedAt(execution.getFinishedAt());
        vo.setDurationMs(execution.getDurationMs());
        vo.setErrorMessage(execution.getErrorMessage());
        vo.setCreateTime(execution.getCreateTime());
        vo.setUpdateTime(execution.getUpdateTime());
        return vo;
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private static String like(String value) {
        return StringUtils.isBlank(value) ? null : "%" + value.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static Date toDate(LocalDateTime value) {
        if (value == null) {
            return null;
        }
        return Date.from(value.atZone(ZoneId.systemDefault()).toInstant());
    }
}
