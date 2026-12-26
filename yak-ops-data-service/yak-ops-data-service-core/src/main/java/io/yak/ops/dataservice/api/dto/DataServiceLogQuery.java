package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceLogQuery {

    private Long apiId;

    private Long consumerId;

    private String callerType;

    private Boolean success;

    private String keyword;

    private Long minDurationMs;

    private String startDate;

    private String endDate;

    private int pageNo = 1;

    private int pageSize = 20;
}
