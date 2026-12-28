package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityTriggerType;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Quality monitor configuration and latest execution projection. */
@Data
@TableName("t_yak_ops_quality_monitor")
public class QualityMonitorPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private String monitorName;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String description;
    private String dimensionTableId;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String whereClause;
    private String ownerName;
    private Boolean blockEnforcementEnabled;
    private String blockPolicyJson;
    private String alertPolicyJson;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer alertGroupId;
    private String workerGroup;
    private String tenantCode;
    private Long taskCode;
    private Long workflowDefinitionCode;
    private Integer revision;
    private DataQualityCheckResult lastCheckResult;
    @TableField(exist = false)
    private DataQualityTriggerType lastTriggerType;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String lastExecutionNo;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date lastRunTime;
    private String createdBy;
    private String updatedBy;
    private Date createTime;
    private Date updateTime;
}
