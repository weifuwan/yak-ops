package io.yak.ops.extract.dataservice.request;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceRuntimeStatusResponse {

    private boolean success;

    private String message;

    private Long apiId;

    private Boolean cacheEnabled;

    private Integer cacheTtlSeconds;

    private Integer cacheMaxEntries;

    private Long cacheEntries;

    private Boolean circuitBreakerEnabled;

    private Integer failureThreshold;

    private Integer recoverySeconds;

    private String circuitState;

    private Date circuitOpenUntil;

    private Long totalCalls;

    private Long successCalls;

    private Long failureCalls;

    private Long clientErrorCalls;

    private Long serverFailureCalls;

    private Long cacheHits;

    private Long circuitRejected;

    private Double successRate;

    private Double cacheHitRate;

    private Long averageDurationMs;

    private Long p95DurationMs;

    private Date lastSuccessAt;

    private Date lastFailureAt;

    private String metricsScope;
}
