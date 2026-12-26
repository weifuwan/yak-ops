package io.yak.ops.dao.model;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.util.Date;

import lombok.Data;

/** Latest problem rule result for a table quality report. */
@Data
public class QualityProblemRuleRow {

    private Long ruleId;
    private String ruleName;
    private String templateName;
    private DataQualityRuleScope ruleScope;
    private DataQualityQualityDimension qualityDimension;
    private DataQualitySeverity severity;
    private String fieldName;
    private String ownerName;
    private DataQualityCheckResult checkResult;
    private String metricValue;
    private String resultMessage;
    private Date businessDate;
}
