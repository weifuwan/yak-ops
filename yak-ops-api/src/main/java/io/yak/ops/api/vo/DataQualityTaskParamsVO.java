package io.yak.ops.api.vo;

import java.util.List;

import lombok.Data;

/** Frozen task parameter snapshot shared by hidden monitor workflows and Data Development nodes. */
@Data
public class DataQualityTaskParamsVO {

    private Long monitorId;
    private String monitorName;
    private String dimensionTableId;
    private String publishId;
    private Integer datasource;
    private String datasourceName;
    private String type;
    private String database;
    private String table;
    private String tableCnName;
    private String whereClause;
    private String owner;
    private String ruleFailureAction;
    private Integer queryTimeoutSeconds;
    private List<DataQualityMonitorRuleVO> rules;
}
