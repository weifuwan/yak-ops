package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.dto.DataServiceMaskPolicyRequest;
import io.yak.ops.dataservice.api.vo.DataServiceMaskPolicyVO;

import java.util.List;

public interface DataServiceMaskPolicyService {

    List<DataServiceMaskPolicyVO> listPolicies(long projectCode);

    DataServiceMaskPolicyVO createPolicy(long projectCode, DataServiceMaskPolicyRequest request);

    DataServiceMaskPolicyVO updatePolicy(long projectCode, long policyId,
                                         DataServiceMaskPolicyRequest request);

    void deletePolicy(long projectCode, long policyId);

    void validateReferences(long projectCode, DataServiceFilterConfig config);
}
