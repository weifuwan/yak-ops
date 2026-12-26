package io.yak.ops.dao.model;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.util.Date;

import lombok.Data;

/** Rule execution row enriched with its monitor execution header for run-record queries. */
@Data
public class QualityRuleExecutionRow {

    private Long id;
    private Long projectCode;
    private Long executionId;
    private Long ruleId;
    private String ruleName;
    private String templateCode;
    private String templateName;
    private DataQualityRuleScope ruleScope;
    private DataQualityQualityDimension qualityDimension;
    private DataQualitySeverity severity;
    private String fieldName;
    private String ownerName;
    private String thresholdsJson;
    private String thresholdSummary;
    private DataQualityCheckResult checkResult;
    private DataQualityIssueDisposition issueDisposition;
    private DataQualityHandleStatus handleStatus;
    private Integer handlingCount;
    private String latestHandlerName;
    private Date latestHandleTime;
    private String latestHandlingContent;
    private String metricValue;
    private String rawMetricValue;
    private String baselineValue;
    private Date baselineDate;
    private Boolean baselineMissing;
    private String compareMetricValue;
    private String compareSql;
    private String resultMessage;
    private String executedSql;
    private String errorMessage;
    private Date startedAt;
    private Date finishedAt;
    private Long durationMs;
    private Date createTime;
    private String executionNo;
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
}
