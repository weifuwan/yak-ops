package io.yak.ops.dataservice.api.vo;

import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceVersionVO {

    private Long id;

    private Long apiId;

    private Integer versionNo;

    private String name;

    private String path;

    private String runtimePath;

    private Long dataSourceId;

    private String sql;

    private List<String> parameterNames = new ArrayList<>();

    private Integer maxRows;

    private Integer timeoutSeconds;

    private Boolean paginationEnabled;

    private String description;

    private DataServiceFilterConfig filterConfig;

    private String status;

    private Boolean current;

    private Date createTime;
}
