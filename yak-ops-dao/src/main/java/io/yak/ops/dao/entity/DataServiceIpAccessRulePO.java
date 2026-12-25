package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_ip_access_rule")
public class DataServiceIpAccessRulePO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long apiId;

    private String ruleType;

    private String networkCidr;

    private String description;

    private Boolean enabled;

    private Date expiresAt;

    private Date createTime;

    private Date updateTime;
}
