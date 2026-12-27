package io.yak.ops.dataservice.api.vo;

import java.util.Date;

import lombok.Data;

@Data
public class DataServiceMaskPolicyVO {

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
