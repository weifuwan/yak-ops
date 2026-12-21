package io.yak.ops.extract.master.transportor;

import java.io.Serializable;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One rule result produced by the DATA_QUALITY Worker plugin. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataQualityRuleResultReport implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long ruleId;
    private String ruleName;
    private String templateCode;
    private String ruleType;
    private String columnName;
    private String checkResult;
    private String metricValue;
    private String expectedValue;
    private String executedSql;
    private String errorMessage;
    private Long durationMs;
}