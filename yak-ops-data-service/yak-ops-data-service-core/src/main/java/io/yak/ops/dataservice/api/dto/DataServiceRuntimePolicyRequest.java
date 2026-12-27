package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceRuntimePolicyRequest {

    private Boolean cacheEnabled;

    private Integer cacheTtlSeconds;

    private Integer cacheMaxEntries;

    private Boolean circuitBreakerEnabled;

    private Integer failureThreshold;

    private Integer recoverySeconds;
}
