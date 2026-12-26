package io.yak.ops.dao.model;

import lombok.Data;

/** Top problem models aggregated from latest rule results. */
@Data
public class QualityProblemTableRow {

    private String dimensionTableId;
    private String tableName;
    private String tableCnName;
    private String datasourceName;
    private String databaseName;
    private Long problemRuleCount;
    private Long strongProblemRuleCount;
}
