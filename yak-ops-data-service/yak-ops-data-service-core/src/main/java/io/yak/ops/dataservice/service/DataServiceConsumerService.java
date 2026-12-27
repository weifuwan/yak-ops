package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceConsumerAccessRequest;
import io.yak.ops.dataservice.api.dto.DataServiceConsumerRequest;
import io.yak.ops.dataservice.api.dto.DataServiceIpAccessRuleRequest;
import io.yak.ops.dataservice.api.dto.DataServiceKeyRequest;
import io.yak.ops.dataservice.api.vo.CreatedDataServiceKeyVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerUsageVO;
import io.yak.ops.dataservice.api.vo.DataServiceConsumerVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessPolicyVO;
import io.yak.ops.dataservice.api.vo.DataServiceIpAccessRuleVO;
import io.yak.ops.dataservice.api.vo.DataServiceKeyVO;

import java.util.List;

public interface DataServiceConsumerService {

    List<DataServiceConsumerVO> listConsumers(long projectCode);

    DataServiceConsumerVO getConsumer(long projectCode, long consumerId);

    DataServiceConsumerVO createConsumer(long projectCode, DataServiceConsumerRequest request);

    DataServiceConsumerVO updateConsumer(long projectCode, long consumerId, DataServiceConsumerRequest request);

    void deleteConsumer(long projectCode, long consumerId);

    DataServiceConsumerVO updateAccess(long projectCode, long consumerId,
                                       DataServiceConsumerAccessRequest request);

    DataServiceConsumerUsageVO getUsage(long projectCode, long consumerId, String range);

    List<DataServiceKeyVO> listKeys(long projectCode, long consumerId);

    CreatedDataServiceKeyVO createKey(long projectCode, long consumerId, DataServiceKeyRequest request);

    DataServiceKeyVO updateKey(long projectCode, long consumerId, long keyId, DataServiceKeyRequest request);

    DataServiceKeyVO setKeyEnabled(long projectCode, long consumerId, long keyId, boolean enabled);

    CreatedDataServiceKeyVO rotateKey(long projectCode, long consumerId, long keyId);

    void deleteKey(long projectCode, long consumerId, long keyId);

    DataServiceIpAccessPolicyVO getIpAccess(long projectCode, long consumerId);

    DataServiceIpAccessPolicyVO setIpAccessMode(long projectCode, long consumerId, String mode);

    DataServiceIpAccessRuleVO createIpAccessRule(long projectCode, long consumerId,
                                                 DataServiceIpAccessRuleRequest request);

    DataServiceIpAccessRuleVO updateIpAccessRule(long projectCode, long consumerId, long ruleId,
                                                 DataServiceIpAccessRuleRequest request);

    void deleteIpAccessRule(long projectCode, long consumerId, long ruleId);
}
