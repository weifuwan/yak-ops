package io.yak.ops.api.dto.dataquality;

import java.util.List;

import lombok.Data;

/** Create/update payload for a quality monitor. */
@Data
public class DataQualityMonitorRequest {

    private String monitorName;
    private String description;
    private String dimensionTableId;
    private String whereClause;
    private String owner;
    private Integer expectedRevision;
    private List<Long> ruleIds;
    private List<DataQualityRuleRequest> newRules;
    private List<CompareDataset> compareDatasets;
    private Boolean blockEnforcementEnabled;
    private List<String> blockPolicy;
    private List<String> alertPolicy;
    private Integer alertGroupId;
    private String workerGroup;
    private String tenantCode;

    @Data
    public static class CompareDataset {

        private String compareName;
        private String dimensionTableId;
        private String filterCondition;
    }
}
