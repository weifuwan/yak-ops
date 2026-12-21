package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;

import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityMonitorVO {

    private Long id;
    private String monitorName;
    private String description;
    private String dimensionTableId;
    private String dimensionTableName;
    private String publishId;
    private String latestPublishId;
    private Boolean stale;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private String tableCnName;
    private String whereClause;
    private String owner;
    private Boolean enabled;
    private Boolean activeExecution;
    private Long taskCode;
    private Long workflowDefinitionCode;
    private Integer revision;
    private DataQualityCheckResult lastResult;
    private String lastExecutionNo;
    private Date lastRunTime;
    private String createdBy;
    private String updatedBy;
    private Date createTime;
    private Date updateTime;
    private DataQualityMonitorSettingVO settings;
    private List<DataQualityMonitorRuleVO> rules;
}
