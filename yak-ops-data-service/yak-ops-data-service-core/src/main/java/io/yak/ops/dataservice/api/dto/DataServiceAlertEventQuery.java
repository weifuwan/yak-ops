package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceAlertEventQuery {

    private Long apiId;

    private Boolean acknowledged;

    private int pageNo = 1;

    private int pageSize = 20;
}
