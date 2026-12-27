package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.mapper.DataServiceApiKeyMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiKeyDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class DataServiceApiKeyDaoImpl extends BaseDao<DataServiceApiKeyPO, DataServiceApiKeyMapper>
        implements DataServiceApiKeyDao {

    public DataServiceApiKeyDaoImpl(@NonNull DataServiceApiKeyMapper mapper) {
        super(mapper);
    }

    @Override
    public List<DataServiceApiKeyPO> queryByApiId(long apiId) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceApiKeyPO>()
                .eq("api_id", apiId).orderByDesc("id"));
    }

    @Override
    public DataServiceApiKeyPO queryByApiIdAndId(long apiId, long keyId) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiKeyPO>()
                .eq("api_id", apiId).eq("id", keyId));
    }

    @Override
    public DataServiceApiKeyPO queryByHash(String hash) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiKeyPO>().eq("key_hash", hash));
    }

    @Override
    public List<DataServiceApiKeyPO> queryByConsumerId(long consumerId) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceApiKeyPO>()
                .eq("consumer_id", consumerId).orderByDesc("id"));
    }

    @Override
    public DataServiceApiKeyPO queryByConsumerIdAndId(long consumerId, long keyId) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiKeyPO>()
                .eq("consumer_id", consumerId).eq("id", keyId));
    }

    @Override
    public List<DataServiceApiKeyPO> queryByConsumerIds(List<Long> consumerIds) {
        if (CollectionUtils.isEmpty(consumerIds)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<DataServiceApiKeyPO>().in("consumer_id", consumerIds));
    }

    @Override
    public void deleteByApiId(long apiId) {
        mybatisMapper.delete(new QueryWrapper<DataServiceApiKeyPO>().eq("api_id", apiId));
    }

    @Override
    public void deleteByConsumerId(long consumerId) {
        mybatisMapper.delete(new QueryWrapper<DataServiceApiKeyPO>().eq("consumer_id", consumerId));
    }
}
