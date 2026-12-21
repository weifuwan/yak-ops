package io.yak.ops.dao.model;

import java.util.Date;

import lombok.Data;

/** Daily grouped quality execution counts used by the overview trend. */
@Data
public class QualityExecutionDailyRow {

    private Date bucketDate;
    private String checkResult;
    private Long executionCount;
}
