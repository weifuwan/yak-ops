package io.yak.ops.dataservice.api.vo;

import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;

import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceApiVO {

    private Long id;

    private String name;

    private String path;

    private String runtimePath;

    private Long dataSourceId;

    private String sql;

    private List<String> parameterNames;

    private Integer maxRows;

    private Integer timeoutSeconds;

    private Boolean paginationEnabled;

    private Boolean enabled;

    private Long publishedVersionId;

    private Integer publishedVersionNo;

    private Boolean draftDirty;

    private String authMode;

    private Boolean cacheEnabled;

    private Integer cacheTtlSeconds;

    private Integer cacheMaxEntries;

    private Boolean circuitBreakerEnabled;

    private Integer failureThreshold;

    private Integer recoverySeconds;

    private String description;

    private DataServiceFilterConfig filterConfig;

    private String directory;

    private List<String> tags;

    private String owner;

    private String visibility;

    private String sourceType;

    private String sourceRef;

    private Long sourceRevisionId;

    private Integer sourceRevisionNo;

    private Date createTime;

    private Date updateTime;
}
