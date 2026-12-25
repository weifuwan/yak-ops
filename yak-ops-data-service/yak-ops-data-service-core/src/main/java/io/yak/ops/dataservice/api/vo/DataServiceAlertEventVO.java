package io.yak.ops.dataservice.api.vo;

import java.math.BigDecimal;
import java.util.Date;

import lombok.Data;

@Data
public class DataServiceAlertEventVO {

    private Long id;

    private Long projectCode;

    private Long apiId;

    private String apiName;

    private String apiPath;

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
