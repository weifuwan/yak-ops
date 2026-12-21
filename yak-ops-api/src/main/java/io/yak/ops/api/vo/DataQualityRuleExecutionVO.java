package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.util.Date;

import lombok.Data;

@Data
public class DataQualityRuleExecutionVO {

    private Long id;
    private Long ruleId;
    private String ruleName;
    private String templateCode;
    private DataQualityRuleType ruleType;
    private String columnName;
    private DataQualityCheckResult checkResult;
    private String metricValue;
    private String expectedValue;
    private String executedSql;
    private String errorMessage;
    private Long durationMs;
    private Date createTime;
}
