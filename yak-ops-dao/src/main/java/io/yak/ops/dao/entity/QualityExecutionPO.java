package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Immutable snapshot and status of one quality check execution. */
@Data
@TableName("t_yak_ops_quality_execution")
public class QualityExecutionPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private String executionNo;
    private Long monitorId;
    private String monitorName;
    private String dimensionTableId;
    private String publishId;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private DataQualityTriggerType triggerType;
    private Integer taskInstanceId;
    private Integer workflowInstanceId;
    private DataQualityExecutionStatus executionStatus;
    private DataQualityCheckResult checkResult;
    private Integer totalRules;
    private Integer passedRules;
    private Integer failedRules;
    private Integer errorRules;
    private Integer notRunRules;
    private String operatorName;
    private Date queuedAt;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date startedAt;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date finishedAt;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Long durationMs;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String errorMessage;
    private Date createTime;
    private Date updateTime;
}
