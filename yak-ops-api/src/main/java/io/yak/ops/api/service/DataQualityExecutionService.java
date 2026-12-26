package io.yak.ops.api.service;

import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityOverviewVO;
import io.yak.ops.api.vo.DataQualityRunRecordVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;
import io.yak.ops.dao.entity.User;

import java.time.LocalDate;
import java.time.LocalDateTime;

public interface DataQualityExecutionService {

    PageInfo<DataQualityExecutionVO> listExecutions(User user, long projectCode, int pageNo, int pageSize,
                                                    Long monitorId, String dimensionTableId, Integer datasourceId,
                                                    String keyword, DataQualityExecutionStatus executionStatus,
                                                    DataQualityCheckResult checkResult,
                                                    DataQualityTriggerType triggerType,
                                                    Boolean hasUnhandledIssue, Long tagId,
                                                    LocalDateTime startTime, LocalDateTime endTime);

    DataQualityExecutionVO getExecution(User user, long projectCode, String executionNo);

    PageInfo<DataQualityRunRecordVO> listRuleExecutions(User user, long projectCode, int pageNo, int pageSize,
                                                        Long ruleId, Long monitorId, String dimensionTableId,
                                                        Integer datasourceId, String ruleKeyword,
                                                        String tableKeyword, String templateCode,
                                                        DataQualityQualityDimension qualityDimension,
                                                        DataQualityCheckResult checkResult,
                                                        DataQualityIssueDisposition issueDisposition,
                                                        DataQualityHandleStatus handleStatus, Boolean problemOnly,
                                                        DataQualitySeverity severity, DataQualityRuleScope ruleScope,
                                                        Long tagId, LocalDateTime startTime, LocalDateTime endTime);

    PageInfo<DataQualityRunRecordVO> getRuleHistory(User user, long projectCode, long ruleId, int pageNo,
                                                    int pageSize, LocalDateTime startTime, LocalDateTime endTime);

    DataQualityOverviewVO getOverview(User user, long projectCode, Integer datasourceId,
                                      LocalDate startDate, LocalDate endDate, String dimensionTableId);
}
