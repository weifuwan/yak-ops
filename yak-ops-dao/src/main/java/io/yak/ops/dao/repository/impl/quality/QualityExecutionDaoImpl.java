package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.mapper.QualityExecutionMapper;
import io.yak.ops.dao.model.QualityExecutionDailyRow;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityExecutionDao;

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
    public IPage<QualityExecutionPO> queryPage(Page<QualityExecutionPO> page, long projectCode, Long monitorId,
                                               DataQualityExecutionStatus status,
                                               DataQualityCheckResult result,
                                               DataQualityTriggerType triggerType,
                                               Date startTime, Date endTime) {
        QueryWrapper<QualityExecutionPO> wrapper = new QueryWrapper<>();
        wrapper.eq("project_code", projectCode);
        if (monitorId != null) {
            wrapper.eq("monitor_id", monitorId);
        }
        if (status != null) {
            wrapper.eq("execution_status", status.getCode());
        }
        if (result != null) {
            wrapper.eq("check_result", result.getCode());
        }
        if (triggerType != null) {
            wrapper.eq("trigger_type", triggerType.getCode());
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
                                                                            long projectCode,
                                                                            int taskInstanceId) {
        return mybatisMapper.queryActiveByWorkflowInstanceIdAndProjectCode(
                workflowInstanceId, projectCode, taskInstanceId);
    }

    @Override
    public QualityExecutionPO queryLatestUnlinkedActiveByMonitorIdAndProjectCode(long monitorId,
                                                                                 long projectCode) {
        return mybatisMapper.queryLatestUnlinkedActiveByMonitorIdAndProjectCode(monitorId, projectCode);
    }

    @Override
    public boolean markFailedIfUnlinked(long id, long projectCode, Date finishedAt,
                                        long durationMs, String errorMessage, Date updateTime) {
        return mybatisMapper.markFailedIfUnlinked(
                id, projectCode, finishedAt, durationMs, errorMessage, updateTime) > 0;
    }

    @Override
    public boolean updateWorkflowInstanceId(long id, long projectCode,
                                            int workflowInstanceId, Date updateTime) {
        return mybatisMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<QualityExecutionPO>()
                        .eq("id", id)
                        .eq("project_code", projectCode)
                        .set("workflow_instance_id", workflowInstanceId)
                        .set("update_time", updateTime)) > 0;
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
        return mybatisMapper.selectList(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode)
                .orderByDesc("queued_at", "id")
                .last("LIMIT " + limit));
    }

    @Override
    public List<QualityExecutionDailyRow> queryDailySummary(long projectCode, Date startTime) {
        return mybatisMapper.queryDailySummary(projectCode, startTime);
    }

    @Override
    public List<Long> queryActiveMonitorIds(long projectCode) {
        return mybatisMapper.queryActiveMonitorIds(projectCode);
    }

    @Override
    public long countByProjectCode(long projectCode) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode));
    }

    @Override
    public long countByProjectCodeAndCheckResult(long projectCode, DataQualityCheckResult result) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode).eq("check_result", result.getCode()));
    }

    @Override
    public long countByProjectCodeAndExecutionStatus(long projectCode, DataQualityExecutionStatus status) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityExecutionPO>()
                .eq("project_code", projectCode).eq("execution_status", status.getCode()));
    }
}
