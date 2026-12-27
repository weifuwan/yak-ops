package io.yak.ops.dataservice.api.vo;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceConsumerUsageVO {

    private Long consumerId;

    private String consumerName;

    private String range;

    private Date startTime;

    private Date endTime;

    private Long totalCalls;

    private Long successCalls;

    private Long failureCalls;

    private Double successRate;

    private Long averageDurationMs;

    private Long totalRows;

    private List<TrendPoint> trend = new ArrayList<>();

    private List<ApiUsage> topApis = new ArrayList<>();

    private List<KeyUsage> keys = new ArrayList<>();

    @Data
    public static class TrendPoint {

        private String time;

        private Long calls;

        private Long successCalls;

        private Long failureCalls;

        private Long averageDurationMs;
    }

    @Data
    public static class ApiUsage {

        private Long apiId;

        private String name;

        private String path;

        private Long calls;

        private Double successRate;

        private Long averageDurationMs;
    }

    @Data
    public static class KeyUsage {

        private Long keyId;

        private String name;

        private String keyPrefix;

        private Boolean enabled;

        private Integer rateLimitPerMinute;

        private Date expiresAt;

        private Date lastUsedAt;

        private Long calls;
    }
}
