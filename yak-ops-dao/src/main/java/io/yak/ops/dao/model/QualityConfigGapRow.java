package io.yak.ops.dao.model;

import lombok.Data;

/** Published model with missing quality configuration. */
@Data
public class QualityConfigGapRow {

    private String dimensionTableId;
    private String tableName;
    private String tableCnName;
    private String tableOwner;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private Long ruleCount;
    private Long enabledRuleCount;
    private Integer monitorMissing;
    private Long alertMissingMonitorCount;
}
