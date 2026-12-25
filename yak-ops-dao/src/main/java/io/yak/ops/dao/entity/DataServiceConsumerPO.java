package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_consumer")
public class DataServiceConsumerPO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectCode;

    private String name;

    private String description;

    private String accessScope;

    private Boolean enabled;

    private Integer defaultRateLimitPerMinute;

    private Date createTime;

    private Date updateTime;
}
