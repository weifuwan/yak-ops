package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_call_log_hourly")
public class DataServiceCallLogHourlyPO {

    private Long projectCode;

    private Long apiId;

    private Date bucketHour;

    private String serviceName;

    private String servicePath;

    private Long totalCalls;

    private Long successCalls;

    private Long failureCalls;

    private Long totalDurationMs;

    private Long totalRows;

    private Date firstCallAt;

    private Date lastCallAt;

    private Date lastSuccessAt;

    private Date lastFailureAt;

    private Date updateTime;
}
