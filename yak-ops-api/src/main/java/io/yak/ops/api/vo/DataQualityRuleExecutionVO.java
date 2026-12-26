package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityRuleExecutionVO {

    private Long id;
    private Long executionId;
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
    private List<DataQualityIssueHandlingVO> handlingRecords;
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
}
