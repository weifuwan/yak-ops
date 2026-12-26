package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_call_log")
public class DataServiceCallLogPO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectCode;

    private Long apiId;

    private String serviceName;

    private String servicePath;

    private String requestId;

    private String callerType;

    private Long apiKeyId;

    private String apiKeyName;

    private String apiKeyPrefix;

    private Long consumerId;

    private String clientIp;

    private String paramsJson;

    private Boolean success;

    private Integer httpStatus;

    private String errorCode;

    private Long durationMs;

    private Integer rowCount;

    private String errorMessage;

    private Date createTime;
}
