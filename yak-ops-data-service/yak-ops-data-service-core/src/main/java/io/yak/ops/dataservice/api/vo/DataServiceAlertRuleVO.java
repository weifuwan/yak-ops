package io.yak.ops.dataservice.api.vo;

import java.math.BigDecimal;
import java.util.Date;

import lombok.Data;

@Data
public class DataServiceAlertRuleVO {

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
