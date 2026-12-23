package io.yak.ops.dao.model;

import lombok.Data;

/** Configuration coverage summary over published modeling tables. */
@Data
public class QualityConfigSummaryRow {

    private Long publishedTableCount;
    private Long configuredTableCount;
    private Long enabledRuleTableCount;
    private Long unenabledRuleTableCount;
    private Long monitorMissingTableCount;
}
