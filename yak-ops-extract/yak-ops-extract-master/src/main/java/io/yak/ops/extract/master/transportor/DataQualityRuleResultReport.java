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
    private String checkResult;
    private String metricValue;
    private String rawMetricValue;
    private String baselineValue;
    private String baselineDate;
    private Boolean baselineMissing;
    private String compareMetricValue;
    private String compareSql;
    private String resultMessage;
    private String executedSql;
    private String errorMessage;
    private Long durationMs;
    private Long startedAt;
    private Long finishedAt;
}
