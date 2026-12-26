package io.yak.ops.dao.model;

import io.yak.ops.common.enums.DataQualityExecutionStatus;

import java.util.Date;

import lombok.Data;

@Data
public class QualityExecutionTrendRow {

    private Date businessDate;
    private DataQualityExecutionStatus executionStatus;
    private Long executionCount;
}
