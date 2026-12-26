package io.yak.ops.api.dto.dataquality;

import java.util.List;

import lombok.Data;

/** Batch enable or disable payload for quality rules. */
@Data
public class DataQualityRuleBatchStatusRequest {

    private List<Long> ids;
    private Boolean enabled;
}
