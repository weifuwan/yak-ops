package io.yak.ops.dataservice.api.vo;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceOverviewVO {

    private String range;

    private Date startTime;

    private Date endTime;

    private Long apiTotal;

    private Long runningApis;

    private Long stoppedApis;

    private Long totalCalls;

    private Long successCalls;

    private Long failureCalls;

    private Long clientErrorCalls;

    private Long serverFailureCalls;

    private Double successRate;

    private Long averageDurationMs;

    private Long totalRows;

    private List<TrendPoint> trend = new ArrayList<>();

    private List<HotApi> hotApis = new ArrayList<>();

    private List<FailureItem> recentFailures = new ArrayList<>();

    private List<StatusStat> statusDistribution = new ArrayList<>();

    private List<ErrorStat> errorDistribution = new ArrayList<>();

    @Data
    public static class StatusStat {

        private Integer status;

        private Long calls;
    }

    @Data
    public static class ErrorStat {

        private String code;

        private Long calls;

        private Integer httpStatus;
    }

    @Data
    public static class TrendPoint {

        private String time;

        private Long calls;

        private Long successCalls;

        private Long failureCalls;

        private Long averageDurationMs;
    }

    @Data
    public static class HotApi {

        private Long apiId;

        private String name;

        private String path;

        private Long calls;

        private Double successRate;

        private Long averageDurationMs;
    }

    @Data
    public static class FailureItem {

        private Long id;

        private Long apiId;

        private String serviceName;

        private String servicePath;

        private String requestId;

        private Integer httpStatus;

        private String errorCode;

        private Long durationMs;

        private String errorMessage;

        private Date createTime;
    }
}
