package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceIpAccessRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceAccessOverviewVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceKeyVO;

import java.util.List;

public interface DataServiceAccessService {

    String setAuthMode(long projectCode, long apiId, String mode);

    List<DataServiceKeyVO> listKeys(long projectCode, long apiId);

    CreatedDataServiceKeyVO createKey(long projectCode, long apiId, DataServiceKeyRequest request);

    DataServiceKeyVO updateKey(long projectCode, long apiId, long keyId, DataServiceKeyRequest request);

    DataServiceKeyVO setKeyEnabled(long projectCode, long apiId, long keyId, boolean enabled);

    CreatedDataServiceKeyVO rotateKey(long projectCode, long apiId, long keyId);

    void deleteKey(long projectCode, long apiId, long keyId);

    DataServiceIpAccessPolicyVO getIpAccess(long projectCode, long apiId);

    DataServiceIpAccessPolicyVO setIpAccessMode(long projectCode, long apiId, String mode);

    DataServiceIpAccessRuleVO createIpAccessRule(long projectCode, long apiId, DataServiceIpAccessRuleRequest request);

    DataServiceIpAccessRuleVO updateIpAccessRule(long projectCode, long apiId, long ruleId,
                                                  DataServiceIpAccessRuleRequest request);

    void deleteIpAccessRule(long projectCode, long apiId, long ruleId);

    List<DataServiceAccessOverviewVO> accessOverview(long projectCode);
}
