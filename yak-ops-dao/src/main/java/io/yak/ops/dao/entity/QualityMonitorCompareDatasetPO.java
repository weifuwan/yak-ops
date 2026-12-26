package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Compare dataset configured for a quality monitor. */
@Data
@TableName("t_yak_ops_quality_monitor_compare_dataset")
public class QualityMonitorCompareDatasetPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private Long monitorId;
    private String compareName;
    private String dimensionTableId;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String filterCondition;
    private String createdBy;
    private String updatedBy;
    private Date createTime;
    private Date updateTime;
}