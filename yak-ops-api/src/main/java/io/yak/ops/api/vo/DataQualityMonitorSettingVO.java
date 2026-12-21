package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.common.enums.DataQualityRunMode;
import io.yak.ops.common.enums.WarningType;

import java.util.Date;

import lombok.Data;

@Data
public class DataQualityMonitorSettingVO {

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
}
