package io.yak.ops.dao.repository.quality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.QualityExecutionPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface QualityExecutionDao extends IDao<QualityExecutionPO> {

    IPage<QualityExecutionPO> queryPage(Page<QualityExecutionPO> page, long projectCode, Long monitorId,
                                        String dimensionTableId, Integer datasourceId, String keywordLike,
                                        DataQualityTriggerType triggerType, DataQualityCheckResult checkResult,
                                        DataQualityExecutionStatus executionStatus, Boolean hasUnhandledIssue,
                                        Long tagId, Date startTime, Date endTime);

    QualityExecutionPO queryByIdAndProjectCode(long id, long projectCode);

    QualityExecutionPO queryByIdAndProjectCodeForUpdate(long id, long projectCode);

    QualityExecutionPO queryByExecutionNoAndProjectCode(String executionNo, long projectCode);

    QualityExecutionPO queryByTaskInstanceIdAndProjectCode(int taskInstanceId, long projectCode);

    QualityExecutionPO queryActiveByWorkflowInstanceIdAndProjectCode(int workflowInstanceId, long projectCode);

    QualityExecutionPO queryActiveByMonitorIdAndProjectCode(long monitorId, long projectCode);

    QualityExecutionPO queryBySourceTaskInstanceId(long monitorId, int sourceTaskInstanceId, long projectCode);

    String queryTaskParamsSnapshotByExecutionNo(String executionNo, long projectCode);

    boolean markFailedIfUnlinked(long id, long projectCode, Date finishedAt, long durationMs,
                                 String errorMessage, Date updateTime);

    boolean updateWorkflowInstanceId(long id, long projectCode, int workflowInstanceId, Date updateTime);

    boolean existsActiveByMonitorId(long projectCode, long monitorId);

    List<QualityExecutionPO> queryRecentByProjectCode(long projectCode, int limit);

    List<QualityExecutionPO> queryRecentByProjectCode(long projectCode, int limit, Integer datasourceId,
                                                      String dimensionTableId, java.time.LocalDate startDate,
                                                      java.time.LocalDate endDate);

    long countByProjectCode(long projectCode);

    long countByProjectCodeAndCheckResult(long projectCode, DataQualityCheckResult result);

    long countByProjectCodeAndExecutionStatus(long projectCode, DataQualityExecutionStatus status);
}
