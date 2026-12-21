package io.yak.ops.extract.master.transportor;

import java.io.Serializable;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Versioned quality execution report sent from Worker to Master. */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class DataQualityReportRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer protocolVersion;
    private String reportType;
    private String executionNo;
    private Integer taskInstanceId;
    private Long projectCode;
    private Long monitorId;
    private String monitorName;
    private String dimensionTableId;
    private String publishId;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private Integer workflowInstanceId;
    private Long scheduleTime;
    private Long startedAt;
    private Long finishedAt;
    private Long durationMs;
    private String operatorName;
    private String workerErrorMessage;
    private Boolean canceled;
    private List<DataQualityRuleResultReport> rules;
}