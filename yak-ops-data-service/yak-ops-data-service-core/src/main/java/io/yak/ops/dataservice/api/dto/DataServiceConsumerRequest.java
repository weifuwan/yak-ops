package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceConsumerRequest {

    private String name;

    private String description;

    private Boolean enabled;

    private Integer defaultRateLimitPerMinute;
}
