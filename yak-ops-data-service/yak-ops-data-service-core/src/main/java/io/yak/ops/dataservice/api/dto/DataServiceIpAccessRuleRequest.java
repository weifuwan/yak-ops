package io.yak.ops.dataservice.api.dto;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceIpAccessRuleRequest {

    private String ruleType;

    private String networkCidr;

    private String description;

    private Boolean enabled;

    private Date expiresAt;
}
