package io.yak.ops.dao.model;

import lombok.Data;

/** Latest rule result counts grouped by quality dimension. */
@Data
public class QualityDimensionStatRow {

    private String fieldName;
    private String qualityDimension;
    private Long detectedCount;
    private Long passedCount;
    private Long problemCount;
}
