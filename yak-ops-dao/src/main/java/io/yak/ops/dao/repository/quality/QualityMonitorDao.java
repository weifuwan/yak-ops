package io.yak.ops.dao.repository.quality;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface QualityMonitorDao extends IDao<QualityMonitorPO> {

    IPage<QualityMonitorPO> queryPage(Page<QualityMonitorPO> page, long projectCode, String keyword,
                                      Boolean enabled, DataQualityCheckResult lastResult,
                                      String dimensionTableId);

    QualityMonitorPO queryByIdAndProjectCode(long id, long projectCode);

    QualityMonitorPO queryByIdAndProjectCodeForUpdate(long id, long projectCode);

    QualityMonitorPO queryByName(long projectCode, String monitorName, Long excludeId);

    QualityMonitorPO queryByTaskCode(long projectCode, long taskCode);

    QualityMonitorPO queryByWorkflowDefinitionCode(long projectCode, long workflowDefinitionCode);

    List<QualityMonitorPO> queryByProjectCode(long projectCode);

    long countByProjectCode(long projectCode);

    long countByProjectCodeAndEnabled(long projectCode, boolean enabled);

    long countByProjectCodeAndLastResult(long projectCode, DataQualityCheckResult lastResult);

    boolean updateLastResult(long id, long projectCode, String executionNo,
                             DataQualityCheckResult lastResult, Date runTime, Date updateTime);
}
