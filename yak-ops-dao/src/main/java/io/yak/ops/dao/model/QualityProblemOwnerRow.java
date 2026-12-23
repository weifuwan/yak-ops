package io.yak.ops.dao.model;

import lombok.Data;

/** Top problem rule owners aggregated from latest rule results. */
@Data
public class QualityProblemOwnerRow {

    private String ownerName;
    private Long problemRuleCount;
    private Long blockRuleCount;
    private Long checkedRuleCount;
    private Long problemTableCount;
}
