package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceApiRequest {

    private String name;

    private String path;

    private Long dataSourceId;

    private String sql;

    private Integer maxRows;

    private Integer timeoutSeconds;

    private Boolean paginationEnabled;

    private Boolean enabled;

    private String description;

    private DataServiceFilterConfig filterConfig;

    private String directory;

    private java.util.List<String> tags;

    private String owner;

    private String visibility;
}
