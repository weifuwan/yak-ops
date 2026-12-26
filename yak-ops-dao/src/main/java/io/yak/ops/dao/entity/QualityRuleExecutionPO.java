package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Evidence and graded result for one rule evaluated during a quality execution. */
@Data
@TableName("t_yak_ops_quality_rule_execution")
public class QualityRuleExecutionPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private Long executionId;
    private Long ruleId;
    private String ruleName;
    private String templateCode;
    private String templateName;
    private DataQualityRuleScope ruleScope;
    private DataQualityQualityDimension qualityDimension;
    private DataQualitySeverity severity;
    private String fieldName;
    private String ownerName;
    private String thresholdsJson;
    private String thresholdSummary;
    private DataQualityCheckResult checkResult;
    private DataQualityIssueDisposition issueDisposition;
    private DataQualityHandleStatus handleStatus;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String metricValue;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String rawMetricValue;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String baselineValue;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date baselineDate;
    private Boolean baselineMissing;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String compareMetricValue;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String compareSql;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String resultMessage;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String executedSql;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String errorMessage;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date startedAt;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date finishedAt;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Long durationMs;
    private Date createTime;
    private Date updateTime;
}
