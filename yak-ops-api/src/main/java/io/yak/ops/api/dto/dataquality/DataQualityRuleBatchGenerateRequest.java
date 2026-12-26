package io.yak.ops.api.dto.dataquality;

import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.util.List;
import java.util.Map;

import lombok.Data;

/** Batch rule generation payload based on one template. */
@Data
public class DataQualityRuleBatchGenerateRequest {

    private String templateCode;
    private String nameSuffix;
    private String description;
    private DataQualityQualityDimension qualityDimension;
    private DataQualitySeverity severity;
    private List<DataQualityRuleRequest.Threshold> thresholds;
    private Map<String, Object> params;
    private Boolean enabled;
    private List<String> dimensionTableIds;
    private Map<String, String> fieldNames;
    private Map<String, Long> monitorIds;
}
