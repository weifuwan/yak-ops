package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.mapper.QualityExecutionMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;

import org.apache.commons.lang3.StringUtils;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class QualityExecutionDaoImpl extends BaseDao<QualityExecutionPO, QualityExecutionMapper>
        implements
            QualityExecutionDao {

    public QualityExecutionDaoImpl(@NonNull QualityExecutionMapper mapper) {
        super(mapper);
    }

    @Override
    public IPage<QualityExecutionPO> queryPage(Page<QualityExecutionPO> page, long projectCode,
                                               Long monitorId, String dimensionTableId, Integer datasourceId,
                                               String keywordLike, DataQualityTriggerType triggerType,
                                               DataQualityCheckResult checkResult,
                                               DataQualityExecutionStatus executionStatus,
                                               Boolean hasUnhandledIssue, Long tagId,
                                               Date startTime, Date endTime) {
        QueryWrapper<QualityExecutionPO> wrapper = new QueryWrapper<>();
        wrapper.eq("project_code", projectCode);
        if (monitorId != null) {
            wrapper.eq("monitor_id", monitorId);
        }
        if (StringUtils.isNotBlank(dimensionTableId)) {
            wrapper.eq("dimension_table_id", dimensionTableId);
        }
        if (datasourceId != null) {
            wrapper.eq("datasource_id", datasourceId);
        }
        if (StringUtils.isNotBlank(keywordLike)) {
            wrapper.and(query -> query
                    .apply("LOWER(monitor_name) LIKE {0}", keywordLike)
                    .or()
                    .apply("LOWER(table_name) LIKE {0}", keywordLike)
                    .or()
                    .apply("LOWER(execution_no) LIKE {0}", keywordLike));
        }
        if (triggerType != null) {
            wrapper.eq("trigger_type", triggerType.getCode());
        }
        if (checkResult != null) {
            wrapper.eq("check_result", checkResult.getCode());
        }
        if (executionStatus != null) {
            wrapper.eq("execution_status", executionStatus.getCode());
        }
        if (Boolean.TRUE.equals(hasUnhandledIssue)) {
            wrapper.apply("EXISTS (SELECT 1 FROM t_yak_ops_quality_rule_execution qre "
                    + "WHERE qre.execution_id = t_yak_ops_quality_execution.id "
                    + "AND qre.project_code = {0} AND qre.handle_status = 'UNHANDLED')", projectCode);
        }
        if (tagId != null) {
            wrapper.apply("EXISTS (SELECT 1 FROM t_yak_ops_quality_monitor_tag mt "
                    + "JOIN t_yak_ops_quality_tag t ON t.id = mt.tag_id AND t.project_code = mt.project_code "
                    + "WHERE mt.monitor_id = t_yak_ops_quality_execution.monitor_id "
                    + "AND mt.project_code = t_yak_ops_quality_execution.project_code AND t.id = {0})", tagId);
        }
        if (startTime != null) {
            wrapper.ge("queued_at", startTime);
        }
        if (endTime != null) {
            wrapper.le("queued_at", endTime);
        }
        wrapper.orderByDesc("queued_at", "id");
        return mybatisMapper.selectPage(page, wrapper);
    }

    @Override
    public QualityExecutionPO queryByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityExecutionPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public QualityExecutionPO queryByIdAndProjectCodeForUpdate(long id, long projectCode) {
        return mybatisMapper.queryByIdAndProjectCodeForUpdate(id, projectCode);
    }

    @Override
    public QualityExecutionPO queryByExecutionNoAndProjectCode(String executionNo, long projectCode) {
        return mybatisMapper.queryByExecutionNoAndProjectCode(executionNo, projectCode);
    }

    @Override
    public QualityExecutionPO queryByTaskInstanceIdAndProjectCode(int taskInstanceId, long projectCode) {
        return mybatisMapper.queryByTaskInstanceIdAndProjectCode(taskInstanceId, projectCode);
    }

    @Override
    public QualityExecutionPO queryActiveByWorkflowInstanceIdAndProjectCode(int workflowInstanceId,
                                                                            long projectCode) {
        return mybatisMapper.queryActiveByWorkflowInstanceIdAndProjectCode(workflowInstanceId, projectCode);
    }

    @Override
    public QualityExecutionPO queryActiveByMonitorIdAndProjectCode(long monitorId, long projectCode) {
        return mybatisMapper.queryActiveByMonitorIdAndProjectCode(monitorId, projectCode);
    }

    @Override
    public QualityExecutionPO queryBySourceTaskInstanceId(long monitorId, int sourceTaskInstanceId,
                                                          long projectCode) {
        return mybatisMapper.queryBySourceTaskInstanceId(monitorId, sourceTaskInstanceId, projectCode);
    }

    @Override
    public String queryTaskParamsSnapshotByExecutionNo(String executionNo, long projectCode) {
        return mybatisMapper.queryTaskParamsSnapshotByExecutionNo(executionNo, projectCode);
    }

    @Override
    public boolean markFailedIfUnlinked(long id, long projectCode, Date finishedAt, long durationMs,
                                        String errorMessage, Date updateTime) {
        return mybatisMapper.markFailedIfUnlinked(id, projectCode, finishedAt, durationMs,
                errorMessage, updateTime) > 0;
    }

    @Override
    public boolean updateWorkflowInstanceId(long id, long projectCode, int workflowInstanceId,
                                            Date updateTime) {
        return mybatisMapper.updateWorkflowInstanceId(id, projectCode, workflowInstanceId, updateTime) > 0;
    }

    @Override
    public boolean existsActiveByMonitorId(long projectCode, long monitorId) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode)
                .eq("monitor_id", monitorId)
                .in("execution_status",
                        DataQualityExecutionStatus.WAITING.getCode(),
                        DataQualityExecutionStatus.RUNNING.getCode())) > 0;
    }

    @Override
    public List<QualityExecutionPO> queryRecentByProjectCode(long projectCode, int limit) {
        int safeLimit = limit <= 0 ? 10 : Math.min(limit, 100);
        return mybatisMapper.selectList(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode)
                .orderByDesc("queued_at", "id")
                .last("LIMIT " + safeLimit));
    }

    @Override
    public List<QualityExecutionPO> queryRecentByProjectCode(long projectCode, int limit, Integer datasourceId,
                                                             String dimensionTableId, java.time.LocalDate startDate,
                                                             java.time.LocalDate endDate) {
        int safeLimit = limit <= 0 ? 10 : Math.min(limit, 100);
        QueryWrapper<QualityExecutionPO> wrapper = new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode);
        if (datasourceId != null) {
            wrapper.eq("datasource_id", datasourceId);
        }
        if (StringUtils.isNotBlank(dimensionTableId)) {
            wrapper.eq("dimension_table_id", dimensionTableId);
        }
        if (startDate != null) {
            wrapper.ge("business_date", java.sql.Date.valueOf(startDate));
        }
        if (endDate != null) {
            wrapper.le("business_date", java.sql.Date.valueOf(endDate));
        }
        return mybatisMapper.selectList(wrapper.orderByDesc("queued_at", "id")
                .last("LIMIT " + safeLimit));
    }

    @Override
    public long countByProjectCode(long projectCode) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode));
    }

    @Override
    public long countByProjectCodeAndCheckResult(long projectCode, DataQualityCheckResult result) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode)
                .eq("check_result", result == null ? null : result.getCode()));
    }

    @Override
    public long countByProjectCodeAndExecutionStatus(long projectCode, DataQualityExecutionStatus status) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode)
                .eq("execution_status", status == null ? null : status.getCode()));
    }
}
