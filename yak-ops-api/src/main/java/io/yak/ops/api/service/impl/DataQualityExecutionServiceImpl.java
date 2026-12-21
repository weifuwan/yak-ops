package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityExecutionService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityOverviewVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.model.QualityExecutionDailyRow;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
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
    private final QualityMonitorDao qualityMonitorDao;

    @Override
    public PageInfo<DataQualityExecutionVO> listExecutions(
                                                           User user, long projectCode, int pageNo, int pageSize,
                                                           Long monitorId,
                                                           DataQualityExecutionStatus status,
                                                           DataQualityCheckResult result,
                                                           DataQualityTriggerType triggerType, LocalDateTime startTime,
                                                           LocalDateTime endTime) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        IPage<QualityExecutionPO> page = qualityExecutionDao.queryPage(
                new Page<QualityExecutionPO>(pageNo, pageSize), projectCode, monitorId,
                status, result, triggerType, toDate(startTime), toDate(endTime));
        List<DataQualityExecutionVO> rows = new ArrayList<>(page.getRecords().size());
        for (QualityExecutionPO execution : page.getRecords()) {
            rows.add(toExecutionVO(execution));
        }
        PageInfo<DataQualityExecutionVO> pageInfo = PageInfo.of(pageNo, pageSize);
        pageInfo.setTotalList(rows);
        pageInfo.setTotal((int) page.getTotal());
        return pageInfo;
    }

    @Override
    public DataQualityExecutionVO getExecution(User user, long projectCode, String executionNo) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        QualityExecutionPO execution = qualityExecutionDao.queryByExecutionNoAndProjectCode(
                executionNo, projectCode);
        if (execution == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        DataQualityExecutionVO result = toExecutionVO(execution);
        List<DataQualityRuleExecutionVO> rules = new ArrayList<>();
        for (QualityRuleExecutionPO rule : qualityRuleExecutionDao.queryByExecutionId(execution.getId())) {
            rules.add(toRuleExecutionVO(rule));
        }
        result.setRules(rules);
        return result;
    }

    @Override
    public DataQualityOverviewVO getOverview(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        DataQualityOverviewVO overview = new DataQualityOverviewVO();
        overview.setMonitorCount(qualityMonitorDao.countByProjectCode(projectCode));
        overview.setEnabledMonitorCount(qualityMonitorDao.countByProjectCodeAndEnabled(projectCode, true));
        overview.setDisabledMonitorCount(qualityMonitorDao.countByProjectCodeAndEnabled(projectCode, false));
        overview.setMonitorPassedCount(qualityMonitorDao.countByProjectCodeAndLastResult(
                projectCode, DataQualityCheckResult.PASSED));
        overview.setMonitorNotPassedCount(qualityMonitorDao.countByProjectCodeAndLastResult(
                projectCode, DataQualityCheckResult.NOT_PASSED));
        overview.setMonitorErrorCount(qualityMonitorDao.countByProjectCodeAndLastResult(
                projectCode, DataQualityCheckResult.ERROR));
        overview.setMonitorNotRunCount(qualityMonitorDao.countByProjectCodeAndLastResult(
                projectCode, DataQualityCheckResult.NOT_RUN));
        overview.setExecutionCount(qualityExecutionDao.countByProjectCode(projectCode));
        overview.setActiveExecutionCount(
                qualityExecutionDao.countByProjectCodeAndExecutionStatus(
                        projectCode, DataQualityExecutionStatus.WAITING)
                        + qualityExecutionDao.countByProjectCodeAndExecutionStatus(
                                projectCode, DataQualityExecutionStatus.RUNNING));
        overview.setPassedExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.PASSED));
        overview.setNotPassedExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.NOT_PASSED));
        overview.setErrorExecutionCount(qualityExecutionDao.countByProjectCodeAndCheckResult(
                projectCode, DataQualityCheckResult.ERROR));

        List<QualityExecutionPO> recent = qualityExecutionDao.queryRecentByProjectCode(projectCode, 30);
        List<DataQualityExecutionVO> recentExecutions = new ArrayList<>();
        List<DataQualityExecutionVO> recentFailures = new ArrayList<>();
        for (QualityExecutionPO execution : recent) {
            DataQualityExecutionVO vo = toExecutionVO(execution);
            if (recentExecutions.size() < 10) {
                recentExecutions.add(vo);
            }
            if (execution.getCheckResult() != null && execution.getCheckResult().isFailure()
                    && recentFailures.size() < 5) {
                recentFailures.add(vo);
            }
        }
        overview.setRecentExecutions(recentExecutions);
        overview.setRecentFailures(recentFailures);
        overview.setTrend(buildTrend(projectCode));
        return overview;
    }

    private List<DataQualityOverviewVO.TrendPoint> buildTrend(long projectCode) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        LocalDate startDay = today.minusDays(13);
        Date startTime = Date.from(startDay.atStartOfDay(zone).toInstant());
        Map<LocalDate, DataQualityOverviewVO.TrendPoint> points = new LinkedHashMap<>();
        for (LocalDate day = startDay; !day.isAfter(today); day = day.plusDays(1)) {
            points.put(day, DataQualityOverviewVO.TrendPoint.builder()
                    .day(day.toString())
                    .passed(0)
                    .notPassed(0)
                    .error(0)
                    .build());
        }
        for (QualityExecutionDailyRow row : qualityExecutionDao.queryDailySummary(projectCode, startTime)) {
            if (row == null || row.getBucketDate() == null) {
                continue;
            }
            LocalDate day = toLocalDate(row.getBucketDate(), zone);
            DataQualityOverviewVO.TrendPoint point = points.get(day);
            if (point == null) {
                continue;
            }
            long count = row.getExecutionCount() == null ? 0L : row.getExecutionCount();
            String result = row.getCheckResult();
            if (DataQualityCheckResult.PASSED.getCode().equalsIgnoreCase(result)) {
                point.setPassed(point.getPassed() + count);
            } else if (DataQualityCheckResult.NOT_PASSED.getCode().equalsIgnoreCase(result)) {
                point.setNotPassed(point.getNotPassed() + count);
            } else if (DataQualityCheckResult.ERROR.getCode().equalsIgnoreCase(result)) {
                point.setError(point.getError() + count);
            }
        }
        return new ArrayList<>(points.values());
    }

    private static LocalDate toLocalDate(Date value, ZoneId zone) {
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate();
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().toLocalDate();
        }
        return value.toInstant().atZone(zone).toLocalDate();
    }

    static DataQualityExecutionVO toExecutionVO(QualityExecutionPO execution) {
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
        vo.setTriggerType(execution.getTriggerType());
        vo.setTaskInstanceId(execution.getTaskInstanceId());
        vo.setWorkflowInstanceId(execution.getWorkflowInstanceId());
        vo.setExecutionStatus(execution.getExecutionStatus());
        vo.setCheckResult(execution.getCheckResult());
        vo.setTotalRules(execution.getTotalRules());
        vo.setPassedRules(execution.getPassedRules());
        vo.setFailedRules(execution.getFailedRules());
        vo.setErrorRules(execution.getErrorRules());
        vo.setNotRunRules(execution.getNotRunRules());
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

    static DataQualityRuleExecutionVO toRuleExecutionVO(QualityRuleExecutionPO rule) {
        DataQualityRuleExecutionVO vo = new DataQualityRuleExecutionVO();
        vo.setId(rule.getId());
        vo.setRuleId(rule.getRuleId());
        vo.setRuleName(rule.getRuleName());
        vo.setTemplateCode(rule.getTemplateCode());
        vo.setRuleType(rule.getRuleType());
        vo.setColumnName(rule.getColumnName());
        vo.setCheckResult(rule.getCheckResult());
        vo.setMetricValue(rule.getMetricValue());
        vo.setExpectedValue(rule.getExpectedValue());
        vo.setExecutedSql(rule.getExecutedSql());
        vo.setErrorMessage(rule.getErrorMessage());
        vo.setDurationMs(rule.getDurationMs());
        vo.setCreateTime(rule.getCreateTime());
        return vo;
    }

    private static Date toDate(LocalDateTime value) {
        return value == null ? null : Date.from(value.atZone(ZoneId.systemDefault()).toInstant());
    }
}
