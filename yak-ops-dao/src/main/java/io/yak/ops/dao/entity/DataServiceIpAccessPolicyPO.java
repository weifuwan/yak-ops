package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_ip_access_policy")
public class DataServiceIpAccessPolicyPO {

    @TableId(value = "api_id", type = IdType.INPUT)
    private Long apiId;

    private String mode;

    private Date updateTime;
}
