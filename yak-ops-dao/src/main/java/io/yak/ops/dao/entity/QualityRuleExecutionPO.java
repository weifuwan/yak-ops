package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Evidence for one rule evaluated during a quality execution. */
@Data
@TableName("t_yak_ops_quality_rule_execution")
public class QualityRuleExecutionPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long executionId;
    private Long ruleId;
    private String ruleName;
    private String templateCode;
    private DataQualityRuleType ruleType;
    private String columnName;
    private DataQualityCheckResult checkResult;
    private String metricValue;
    private String expectedValue;
    private String executedSql;
    private String errorMessage;
    private Long durationMs;
    private Date createTime;
}
