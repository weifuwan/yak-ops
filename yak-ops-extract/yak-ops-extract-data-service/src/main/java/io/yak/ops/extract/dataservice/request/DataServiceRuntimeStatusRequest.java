package io.yak.ops.extract.dataservice.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DataServiceRuntimeStatusRequest {

    private Long projectCode;

    private Long apiId;
}
