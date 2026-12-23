package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Association between a quality monitor and a standalone quality rule. */
@Data
@TableName("t_yak_ops_quality_monitor_rule")
public class QualityMonitorRulePO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private Long monitorId;
    private Long ruleId;
    private Date createTime;
}
