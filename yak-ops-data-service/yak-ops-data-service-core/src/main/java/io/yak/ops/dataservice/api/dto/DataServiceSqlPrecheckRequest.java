package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceSqlPrecheckRequest {

    private Long dataSourceId;

    private String sql;
}
