package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.common.enums.DataQualityRunMode;
import io.yak.ops.common.enums.WarningType;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Execution, schedule, and alert settings of one quality monitor. */
@Data
@TableName("t_yak_ops_quality_monitor_setting")
public class QualityMonitorSettingPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "monitor_id", type = IdType.INPUT)
    private Long monitorId;
    private DataQualityRunMode runMode;
    private String cronExpression;
    private Date scheduleStartTime;
    private Date scheduleEndTime;
    private String scheduleTimezone;
    private DataQualityRuleFailureAction ruleFailureAction;
    private WarningType warningType;
    private Integer warningGroupId;
    private String workerGroup;
    private String tenantCode;
    private Date createTime;
    private Date updateTime;
}
