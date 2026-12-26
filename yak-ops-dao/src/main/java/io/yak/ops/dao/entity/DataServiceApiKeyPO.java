package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_api_key")
public class DataServiceApiKeyPO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long apiId;

    private Long consumerId;

    private String name;

    private String keyPrefix;

    private String keyHash;

    private Boolean enabled;

    private Integer rateLimitPerMinute;

    private Date expiresAt;

    private Date lastUsedAt;

    private Date createTime;

    private Date updateTime;
}
