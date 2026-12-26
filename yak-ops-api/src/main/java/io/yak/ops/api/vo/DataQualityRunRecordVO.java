package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityRunRecordVO {

    private Long id;
    private Long executionId;
    private String executionNo;
    private Long ruleId;
    private String ruleName;
    private String templateCode;
    private String templateName;
    private DataQualityRuleScope ruleScope;
    private DataQualityQualityDimension qualityDimension;
    private String qualityDimensionLabel;
    private DataQualitySeverity severity;
    private String fieldName;
    private String thresholdSummary;
    private List<DataQualityRuleThresholdVO> thresholds;
    private DataQualityCheckResult checkResult;
    private DataQualityIssueDisposition issueDisposition;
    private DataQualityHandleStatus handleStatus;
    private Integer handlingCount;
    private String latestHandlerName;
    private Date latestHandleTime;
    private String latestHandlingContent;
    private String metricValue;
    private String resultMessage;
    private String executedSql;
    private String errorMessage;
    private Date startedAt;
    private Date finishedAt;
    private Long durationMs;
    private Long monitorId;
    private String monitorName;
    private String dimensionTableId;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private String tableCnName;
    private String tableOwner;
    private Date businessDate;
    private DataQualityTriggerType triggerType;
    private Integer sourceTaskInstanceId;
    private Integer taskInstanceId;
    private Integer workflowInstanceId;
    private List<DataQualityTagVO> tags = new ArrayList<>();
}
