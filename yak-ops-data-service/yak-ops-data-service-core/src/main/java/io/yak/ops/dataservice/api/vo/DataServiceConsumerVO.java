package io.yak.ops.dataservice.api.vo;

import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceConsumerVO {

    private Long id;

    private String name;

    private String description;

    private Boolean enabled;

    private String accessScope;

    private List<Long> apiIds;

    private Integer apiCount;

    private Integer keyCount;

    private Integer activeKeyCount;

    private String ipAccessMode;

    private Integer ipRuleCount;

    private Integer defaultRateLimitPerMinute;

    private Date createTime;

    private Date updateTime;
}
