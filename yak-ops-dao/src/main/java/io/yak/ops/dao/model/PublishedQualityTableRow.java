package io.yak.ops.dao.model;

import java.util.Date;

import lombok.Data;

/** Joined metadata row for one submitted modeling table with a successful publish. */
@Data
public class PublishedQualityTableRow {

    private String dimensionTableId;
    private String dimensionTableName;
    private String tableCnName;
    private String tableRemark;
    private String tableOwner;
    private String publishId;
    private Integer publishVersionNumber;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String targetTable;
    private Date publishTime;
    private Date tableCreateTime;
    private Integer fieldCount;
    private Integer ruleCount;
    private Integer enabledRuleCount;
    private Integer linkedRuleCount;
    private Integer monitorCount;
}
