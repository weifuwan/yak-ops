package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_consumer_api_grant")
public class DataServiceConsumerApiGrantPO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long consumerId;

    private Long apiId;

    private Date createTime;
}
