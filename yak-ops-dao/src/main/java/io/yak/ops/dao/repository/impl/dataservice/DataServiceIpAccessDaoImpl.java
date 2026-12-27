package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceConsumerIpAccessPolicyPO;
import io.yak.ops.dao.entity.DataServiceConsumerIpAccessRulePO;
import io.yak.ops.dao.entity.DataServiceIpAccessPolicyPO;
import io.yak.ops.dao.entity.DataServiceIpAccessRulePO;
import io.yak.ops.dao.mapper.DataServiceConsumerIpAccessPolicyMapper;
import io.yak.ops.dao.mapper.DataServiceConsumerIpAccessRuleMapper;
import io.yak.ops.dao.mapper.DataServiceIpAccessPolicyMapper;
import io.yak.ops.dao.mapper.DataServiceIpAccessRuleMapper;
import io.yak.ops.dao.repository.dataservice.DataServiceIpAccessDao;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;

import lombok.NonNull;

@Repository
public class DataServiceIpAccessDaoImpl implements DataServiceIpAccessDao {

    private final DataServiceIpAccessPolicyMapper apiPolicyMapper;
    private final DataServiceIpAccessRuleMapper apiRuleMapper;
    private final DataServiceConsumerIpAccessPolicyMapper consumerPolicyMapper;
    private final DataServiceConsumerIpAccessRuleMapper consumerRuleMapper;

    public DataServiceIpAccessDaoImpl(@NonNull DataServiceIpAccessPolicyMapper apiPolicyMapper,
                                      @NonNull DataServiceIpAccessRuleMapper apiRuleMapper,
                                      @NonNull DataServiceConsumerIpAccessPolicyMapper consumerPolicyMapper,
                                      @NonNull DataServiceConsumerIpAccessRuleMapper consumerRuleMapper) {
        this.apiPolicyMapper = apiPolicyMapper;
        this.apiRuleMapper = apiRuleMapper;
        this.consumerPolicyMapper = consumerPolicyMapper;
        this.consumerRuleMapper = consumerRuleMapper;
    }

    @Override
    public String queryApiMode(long apiId) {
        DataServiceIpAccessPolicyPO policy = apiPolicyMapper.selectById(apiId);
        return policy == null ? "NONE" : policy.getMode();
    }

    @Override
    public void saveApiMode(DataServiceIpAccessPolicyPO policy) {
        policy.setUpdateTime(new Date());
        if (apiPolicyMapper.selectById(policy.getApiId()) == null) {
            apiPolicyMapper.insert(policy);
        } else {
            apiPolicyMapper.update(policy, new UpdateWrapper<DataServiceIpAccessPolicyPO>()
                    .eq("api_id", policy.getApiId()));
        }
    }

    @Override
    public List<DataServiceIpAccessRulePO> queryApiRules(long apiId) {
        return apiRuleMapper.selectList(new QueryWrapper<DataServiceIpAccessRulePO>()
                .eq("api_id", apiId).orderByAsc("id"));
    }

    @Override
    public DataServiceIpAccessRulePO queryApiRule(long apiId, long ruleId) {
        return apiRuleMapper.selectOne(new QueryWrapper<DataServiceIpAccessRulePO>()
                .eq("api_id", apiId).eq("id", ruleId));
    }

    @Override
    public DataServiceIpAccessRulePO queryApiRule(long ruleId) {
        return apiRuleMapper.selectById(ruleId);
    }

    @Override
    public void insertApiRule(DataServiceIpAccessRulePO rule) {
        apiRuleMapper.insert(rule);
    }

    @Override
    public void updateApiRule(DataServiceIpAccessRulePO rule) {
        rule.setUpdateTime(new Date());
        apiRuleMapper.updateById(rule);
    }

    @Override
    public void deleteApiRule(long ruleId) {
        apiRuleMapper.deleteById(ruleId);
    }

    @Override
    public void deleteByApiId(long apiId) {
        apiPolicyMapper.deleteById(apiId);
        apiRuleMapper.delete(new QueryWrapper<DataServiceIpAccessRulePO>().eq("api_id", apiId));
    }

    @Override
    public boolean existsApiRule(long apiId, String ruleType, String networkCidr, Long excludeId) {
        QueryWrapper<DataServiceIpAccessRulePO> wrapper = new QueryWrapper<DataServiceIpAccessRulePO>()
                .eq("api_id", apiId).eq("rule_type", ruleType).eq("network_cidr", networkCidr);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return apiRuleMapper.selectCount(wrapper) > 0;
    }

    @Override
    public String queryConsumerMode(long consumerId) {
        DataServiceConsumerIpAccessPolicyPO policy = consumerPolicyMapper.selectById(consumerId);
        return policy == null ? "NONE" : policy.getMode();
    }

    @Override
    public void saveConsumerMode(DataServiceConsumerIpAccessPolicyPO policy) {
        policy.setUpdateTime(new Date());
        if (consumerPolicyMapper.selectById(policy.getConsumerId()) == null) {
            consumerPolicyMapper.insert(policy);
        } else {
            consumerPolicyMapper.update(policy, new UpdateWrapper<DataServiceConsumerIpAccessPolicyPO>()
                    .eq("consumer_id", policy.getConsumerId()));
        }
    }

    @Override
    public List<DataServiceConsumerIpAccessRulePO> queryConsumerRules(long consumerId) {
        return consumerRuleMapper.selectList(new QueryWrapper<DataServiceConsumerIpAccessRulePO>()
                .eq("consumer_id", consumerId).orderByAsc("id"));
    }

    @Override
    public DataServiceConsumerIpAccessRulePO queryConsumerRule(long consumerId, long ruleId) {
        return consumerRuleMapper.selectOne(new QueryWrapper<DataServiceConsumerIpAccessRulePO>()
                .eq("consumer_id", consumerId).eq("id", ruleId));
    }

    @Override
    public DataServiceConsumerIpAccessRulePO queryConsumerRule(long ruleId) {
        return consumerRuleMapper.selectById(ruleId);
    }

    @Override
    public void insertConsumerRule(DataServiceConsumerIpAccessRulePO rule) {
        consumerRuleMapper.insert(rule);
    }

    @Override
    public void updateConsumerRule(DataServiceConsumerIpAccessRulePO rule) {
        rule.setUpdateTime(new Date());
        consumerRuleMapper.updateById(rule);
    }

    @Override
    public void deleteConsumerRule(long ruleId) {
        consumerRuleMapper.deleteById(ruleId);
    }

    @Override
    public void deleteByConsumerId(long consumerId) {
        consumerPolicyMapper.deleteById(consumerId);
        consumerRuleMapper.delete(new QueryWrapper<DataServiceConsumerIpAccessRulePO>()
                .eq("consumer_id", consumerId));
    }

    @Override
    public boolean existsConsumerRule(long consumerId, String ruleType, String networkCidr, Long excludeId) {
        QueryWrapper<DataServiceConsumerIpAccessRulePO> wrapper = new QueryWrapper<DataServiceConsumerIpAccessRulePO>()
                .eq("consumer_id", consumerId).eq("rule_type", ruleType).eq("network_cidr", networkCidr);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return consumerRuleMapper.selectCount(wrapper) > 0;
    }
}
