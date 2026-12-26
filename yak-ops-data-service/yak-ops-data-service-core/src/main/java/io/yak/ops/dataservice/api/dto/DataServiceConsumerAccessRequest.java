package io.yak.ops.dataservice.api.dto;

import java.util.List;

import lombok.Data;

@Data
public class DataServiceConsumerAccessRequest {

    private String accessScope;

    private List<Long> apiIds;
}
