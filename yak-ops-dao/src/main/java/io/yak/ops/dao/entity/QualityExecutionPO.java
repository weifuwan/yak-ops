package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityIssueDisposition;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Immutable snapshot and status of one quality monitor execution. */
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
    private String tableCnName;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String whereClause;
    private String tableOwner;
    private String monitorOwner;
    private Date businessDate;
    private DataQualityTriggerType triggerType;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Long sourceWorkflowDefinitionCode;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Long sourceTaskCode;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer sourceWorkflowInstanceId;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer sourceTaskInstanceId;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer taskInstanceId;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer workflowInstanceId;
    private DataQualityExecutionStatus executionStatus;
    private DataQualityCheckResult checkResult;
    private Integer totalRules;
    private Integer passedRules;
    private Integer orangeRules;
    private Integer redRules;
    private Integer checkFailedRules;
    private Integer notRunRules;
    private DataQualityIssueDisposition issueDisposition;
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
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String taskParamsSnapshot;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer alertGroupId;
    private Date createTime;
    private Date updateTime;
}
