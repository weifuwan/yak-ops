package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.util.ArrayList;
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
    private String tableCnName;
    private String whereClause;
    private String tableOwner;
    private String monitorOwner;
    private Date businessDate;
    private DataQualityTriggerType triggerType;
    private Long sourceWorkflowDefinitionCode;
    private Long sourceTaskCode;
    private Integer sourceWorkflowInstanceId;
    private Integer sourceTaskInstanceId;
    private Integer taskInstanceId;
    private Integer workflowInstanceId;
    private DataQualityExecutionStatus executionStatus;
    private DataQualityCheckResult checkResult;
    private Integer totalRules;
    private Integer passedRules;
    private Integer orangeRules;
    private Integer redRules;
    private Integer checkFailedRules;
    private Integer notRunRules;
    private Integer unhandledRules;
    private DataQualityIssueDisposition issueDisposition;
    private String operatorName;
    private Date queuedAt;
    private Date startedAt;
    private Date finishedAt;
    private Long durationMs;
    private String errorMessage;
    private Date createTime;
    private Date updateTime;
    private List<DataQualityRuleExecutionVO> rules;
    private List<DataQualityTagVO> tags = new ArrayList<>();
}
