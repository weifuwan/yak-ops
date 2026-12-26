package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.UserType;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;

@Data
@TableName("t_yak_ops_user")
public class User {

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String userName;

    @JsonIgnore
    private String userPassword;

    private String email;

    private String phone;

    private UserType userType;

    @TableField(exist = false)
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Integer projectPerm;

    private int tenantId;

    private int state;

    @TableField(exist = false)
    private String tenantCode;

    @TableField(exist = false)
    private String queueName;

    @TableField(exist = false)
    private String alertGroup;

    private String queue;

    private String timeZone;

    private Date createTime;

    private Date updateTime;

}
