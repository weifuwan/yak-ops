package io.yak.ops.dataservice.api.dto;

import java.math.BigDecimal;

import lombok.Data;

@Data
public class DataServiceAlertRuleRequest {

    private String name;

    private String metric;

    private BigDecimal thresholdValue;

    private Integer windowMinutes;

    private Integer minSamples;

    private Integer cooldownSeconds;

    private Boolean notifyInSite;

    private String webhookUrl;

    private Boolean enabled;
}
