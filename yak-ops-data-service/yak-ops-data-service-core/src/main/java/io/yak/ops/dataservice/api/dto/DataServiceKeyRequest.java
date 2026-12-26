package io.yak.ops.dataservice.api.dto;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceKeyRequest {

    private String name;

    private Integer rateLimitPerMinute;

    private Date expiresAt;
}
