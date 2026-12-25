package io.yak.ops.extract.dataservice.request;

import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DataServiceTestRequest {

    private Long projectCode;

    private Long apiId;

    private Map<String, String> parameters;
}
