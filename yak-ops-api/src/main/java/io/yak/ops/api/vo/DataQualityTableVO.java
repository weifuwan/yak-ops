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
    private String publishId;
    private Integer publishVersionNumber;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String targetTable;
    private Date publishTime;
    private Integer fieldCount;
    private List<DataQualityTableFieldVO> fields;
}
