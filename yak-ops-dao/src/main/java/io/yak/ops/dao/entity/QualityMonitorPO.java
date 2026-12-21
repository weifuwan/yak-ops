package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCheckResult;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Quality monitor definition and its latest execution projection. */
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
    private String publishId;
    private Integer datasourceId;
    private String datasourceName;
    private String databaseName;
    private String tableName;
    private String tableCnName;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String whereClause;
    private String owner;
    private Boolean enabled;
    private Long taskCode;
    private Long workflowDefinitionCode;
    private Integer revision;
    private DataQualityCheckResult lastResult;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String lastExecutionNo;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Date lastRunTime;
    private String createdBy;
    private String updatedBy;
    private Date createTime;
    private Date updateTime;
}
