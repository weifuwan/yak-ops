package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_mask_policy")
public class DataServiceMaskPolicyPO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectCode;

    private String name;

    private String maskType;

    private String pattern;

    private String replacement;

    private String description;

    private Boolean builtin;

    private Boolean enabled;

    private Date createTime;

    private Date updateTime;
}
