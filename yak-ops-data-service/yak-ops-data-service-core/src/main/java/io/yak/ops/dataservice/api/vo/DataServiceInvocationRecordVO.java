package io.yak.ops.dataservice.api.vo;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceInvocationRecordVO {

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
