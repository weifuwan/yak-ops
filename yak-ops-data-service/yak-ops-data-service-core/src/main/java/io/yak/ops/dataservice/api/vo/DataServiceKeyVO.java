package io.yak.ops.dataservice.api.vo;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceKeyVO {

    private Long id;

    private Long apiId;

    private Long consumerId;

    private String name;

    private String keyPrefix;

    private Boolean enabled;

    private Integer rateLimitPerMinute;

    private Date expiresAt;

    private Date lastUsedAt;

    private Date createTime;

    private Date updateTime;
}
