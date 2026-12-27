package io.yak.ops.dao.entity;

import java.math.BigDecimal;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_alert_event")
public class DataServiceAlertEventPO {

    public static final String WEBHOOK_SKIPPED = "SKIPPED";

    public static final String WEBHOOK_SENT = "SENT";

    public static final String WEBHOOK_FAILED = "FAILED";

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectCode;

    private Long apiId;

    private Long ruleId;

    private String ruleName;

    private String metric;

    private BigDecimal thresholdValue;

    private BigDecimal observedValue;

    private Integer sampleCount;

    private Integer windowMinutes;

    private String message;

    private String webhookStatus;

    private String webhookError;

    private Boolean acknowledged;

    private Date acknowledgedAt;

    private Date createTime;
}
