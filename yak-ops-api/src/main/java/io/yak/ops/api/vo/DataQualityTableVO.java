package io.yak.ops.api.vo;

import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityTableVO {

    private String dimensionTableId;
    private String dimensionTableName;
    private String tableCnName;
    private String remark;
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
    private List<DataQualityTableFieldVO> fields;
}
