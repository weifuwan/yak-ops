package io.yak.ops.api.vo;

import java.util.Date;

import lombok.Data;

/** One handling record of a quality issue. */
@Data
public class DataQualityIssueHandlingVO {

    private Long id;
    private Long executionId;
    private Long ruleExecutionId;
    private Long ruleId;
    private String handlingType;
    private String feedbackType;
    private String content;
    private String handlerName;
    private Date handleTime;
    private Date createTime;
}
