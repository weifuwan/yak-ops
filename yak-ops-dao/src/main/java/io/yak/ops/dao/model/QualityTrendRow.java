package io.yak.ops.dao.model;

import java.util.Date;

import lombok.Data;

/** Daily rule result counts grouped by business date. */
@Data
public class QualityTrendRow {

    private String qualityDimension;
    private Date businessDate;
    private Long totalCount;
    private Long passedCount;
    private Long orangeCount;
    private Long redCount;
    private Long checkFailedCount;
}
