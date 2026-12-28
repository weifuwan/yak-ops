package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.util.ArrayList;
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
    private String tableCnName;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private String tableOwner;
    private String whereClause;
    private String ownerName;
    private Boolean blockEnforcementEnabled;
    private List<String> blockPolicy = new ArrayList<>();
    private List<String> alertPolicy = new ArrayList<>();
    private Integer alertGroupId;
    private String workerGroup;
    private String tenantCode;
    private Integer ruleCount;
    private Integer enabledRuleCount;
    private Long taskCode;
    private Long workflowDefinitionCode;
    private Integer revision;
    private DataQualityCheckResult lastCheckResult;
    private DataQualityTriggerType lastTriggerType;
    private String lastExecutionNo;
    private Date lastRunTime;
    private Date createTime;
    private Date updateTime;
    private List<DataQualityTagVO> tags = new ArrayList<>();
    private List<CompareDatasetVO> compareDatasets = new ArrayList<>();
    private List<DataQualityRuleVO> rules = new ArrayList<>();

    @Data
    public static class CompareDatasetVO {

        private String compareName;
        private String dimensionTableId;
        private String filterCondition;
    }
}
