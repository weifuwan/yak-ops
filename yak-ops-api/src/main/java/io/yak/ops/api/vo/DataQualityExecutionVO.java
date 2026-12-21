package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityExecutionVO {

    private Long id;
    private String executionNo;
    private Long monitorId;
    private String monitorName;
    private String dimensionTableId;
    private String publishId;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private DataQualityTriggerType triggerType;
    private Integer taskInstanceId;
    private Integer workflowInstanceId;
    private DataQualityExecutionStatus executionStatus;
    private DataQualityCheckResult checkResult;
    private Integer totalRules;
    private Integer passedRules;
    private Integer failedRules;
    private Integer errorRules;
    private Integer notRunRules;
    private String operatorName;
    private Date queuedAt;
    private Date startedAt;
    private Date finishedAt;
    private Long durationMs;
    private String errorMessage;
    private Date createTime;
    private Date updateTime;
    private List<DataQualityRuleExecutionVO> rules;
}
