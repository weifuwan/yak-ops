package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceConsumerIpAccessPolicyPO;
import io.yak.ops.dao.entity.DataServiceConsumerIpAccessRulePO;
import io.yak.ops.dao.entity.DataServiceIpAccessPolicyPO;
import io.yak.ops.dao.entity.DataServiceIpAccessRulePO;

import java.util.List;

public interface DataServiceIpAccessDao {

    String queryApiMode(long apiId);

    void saveApiMode(DataServiceIpAccessPolicyPO policy);

    List<DataServiceIpAccessRulePO> queryApiRules(long apiId);

    DataServiceIpAccessRulePO queryApiRule(long apiId, long ruleId);

    DataServiceIpAccessRulePO queryApiRule(long ruleId);

    void insertApiRule(DataServiceIpAccessRulePO rule);

    void updateApiRule(DataServiceIpAccessRulePO rule);

    void deleteApiRule(long ruleId);

    void deleteByApiId(long apiId);

    boolean existsApiRule(long apiId, String ruleType, String networkCidr, Long excludeId);

    String queryConsumerMode(long consumerId);

    void saveConsumerMode(DataServiceConsumerIpAccessPolicyPO policy);

    List<DataServiceConsumerIpAccessRulePO> queryConsumerRules(long consumerId);

    DataServiceConsumerIpAccessRulePO queryConsumerRule(long consumerId, long ruleId);

    DataServiceConsumerIpAccessRulePO queryConsumerRule(long ruleId);

    void insertConsumerRule(DataServiceConsumerIpAccessRulePO rule);

    void updateConsumerRule(DataServiceConsumerIpAccessRulePO rule);

    void deleteConsumerRule(long ruleId);

    void deleteByConsumerId(long consumerId);

    boolean existsConsumerRule(long consumerId, String ruleType, String networkCidr, Long excludeId);
}
