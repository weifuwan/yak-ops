package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Audit trail of handling actions for one quality rule execution issue. */
@Data
@TableName("t_yak_ops_quality_issue_handling")
public class QualityIssueHandlingPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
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
