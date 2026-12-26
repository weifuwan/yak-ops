package io.yak.ops.dataservice.api.vo;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceIpAccessRuleVO {

    private Long id;

    private Long apiId;

    private Long consumerId;

    private String ruleType;

    private String networkCidr;

    private String description;

    private Boolean enabled;

    private Date expiresAt;

    private Date createTime;

    private Date updateTime;
}
