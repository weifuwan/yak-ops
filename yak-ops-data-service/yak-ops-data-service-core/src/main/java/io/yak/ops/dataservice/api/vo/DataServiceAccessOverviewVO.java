package io.yak.ops.dataservice.api.vo;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceAccessOverviewVO {

    private Long apiId;

    private String name;

    private String path;

    private String runtimePath;

    private List<String> parameterNames = new ArrayList<>();

    private Boolean enabled;

    private String authMode;

    private String ipAccessMode;

    private Integer apiKeyCount;

    private Integer activeApiKeyCount;

    private Integer allowlistRuleCount;

    private Integer activeAllowlistRuleCount;

    private Integer denylistRuleCount;

    private Integer activeDenylistRuleCount;

    private Date updateTime;
}
