package io.yak.ops.api.service;

import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityOverviewVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.User;

import java.time.LocalDateTime;

public interface DataQualityExecutionService {

    PageInfo<DataQualityExecutionVO> listExecutions(User user, long projectCode, int pageNo, int pageSize,
                                                    Long monitorId, DataQualityExecutionStatus status,
                                                    DataQualityCheckResult result,
                                                    DataQualityTriggerType triggerType,
                                                    LocalDateTime startTime, LocalDateTime endTime);

    DataQualityExecutionVO getExecution(User user, long projectCode, String executionNo);

    DataQualityOverviewVO getOverview(User user, long projectCode);
}
