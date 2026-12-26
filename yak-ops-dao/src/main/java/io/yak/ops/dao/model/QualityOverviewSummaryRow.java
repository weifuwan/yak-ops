package io.yak.ops.dao.model;

import lombok.Data;

/** Aggregated latest rule results for the quality overview dashboard. */
@Data
public class QualityOverviewSummaryRow {

    private Long checkedTableCount;
    private Long problemTableCount;
    private Long strongProblemTableCount;
    private Long weakProblemTableCount;
    private Long detectedRuleCount;
    private Long passedRuleCount;
    private Long orangeRuleCount;
    private Long redRuleCount;
    private Long checkFailedRuleCount;
    private Long strongRedRuleCount;
    private Long strongOrangeRuleCount;
    private Long strongCheckFailedRuleCount;
    private Long weakRedRuleCount;
    private Long weakOrangeRuleCount;
    private Long weakCheckFailedRuleCount;
}
