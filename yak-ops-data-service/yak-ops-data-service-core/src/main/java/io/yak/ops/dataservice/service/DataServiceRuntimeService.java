package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceRuntimePolicyRequest;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;

public interface DataServiceRuntimeService {

    DataServiceRuntimeStatusVO snapshot(long projectCode, long apiId);

    DataServiceRuntimeStatusVO updatePolicy(long projectCode, long apiId,
                                            DataServiceRuntimePolicyRequest request);
}
