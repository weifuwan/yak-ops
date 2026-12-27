package io.yak.ops.dao.entity;

import java.math.BigDecimal;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_alert_rule")
public class DataServiceAlertRulePO {

    public static final String METRIC_FAILURE_RATE = "FAILURE_RATE";

    public static final String METRIC_SERVER_ERROR_RATE = "SERVER_ERROR_RATE";

    public static final String METRIC_AVG_DURATION_MS = "AVG_DURATION_MS";

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectCode;

    private Long apiId;

    private String name;

    private String metric;

    private BigDecimal thresholdValue;

    private Integer windowMinutes;

    private Integer minSamples;

    private Integer cooldownSeconds;

    private Boolean notifyInSite;

    private String webhookUrl;

    private Boolean enabled;

    private Date lastTriggeredAt;

    private Date createTime;

    private Date updateTime;
}
