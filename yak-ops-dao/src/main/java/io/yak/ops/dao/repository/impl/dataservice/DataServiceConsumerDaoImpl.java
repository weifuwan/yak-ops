package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceConsumerApiGrantPO;
import io.yak.ops.dao.entity.DataServiceConsumerPO;
import io.yak.ops.dao.mapper.DataServiceConsumerApiGrantMapper;
import io.yak.ops.dao.mapper.DataServiceConsumerMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceConsumerDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;

import lombok.NonNull;

@Repository
public class DataServiceConsumerDaoImpl extends BaseDao<DataServiceConsumerPO, DataServiceConsumerMapper>
        implements DataServiceConsumerDao {

    private final DataServiceConsumerApiGrantMapper grantMapper;

    public DataServiceConsumerDaoImpl(@NonNull DataServiceConsumerMapper mapper,
                                      @NonNull DataServiceConsumerApiGrantMapper grantMapper) {
        super(mapper);
        this.grantMapper = grantMapper;
    }

    @Override
    public List<DataServiceConsumerPO> queryByProject(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceConsumerPO>()
                .eq("project_code", projectCode).orderByDesc("update_time", "id"));
    }

    @Override
    public DataServiceConsumerPO queryByIdAndProject(long consumerId, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceConsumerPO>()
                .eq("id", consumerId).eq("project_code", projectCode));
    }

    @Override
    public boolean existsName(long projectCode, String name, Long excludeId) {
        QueryWrapper<DataServiceConsumerPO> wrapper = new QueryWrapper<DataServiceConsumerPO>()
                .eq("project_code", projectCode).eq("name", name);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return mybatisMapper.selectCount(wrapper) > 0;
    }

    @Override
    public List<Long> queryGrantedApiIds(long consumerId) {
        List<DataServiceConsumerApiGrantPO> grants = grantMapper.selectList(
                new QueryWrapper<DataServiceConsumerApiGrantPO>().eq("consumer_id", consumerId).orderByAsc("api_id"));
        List<Long> result = new ArrayList<>(grants.size());
        for (DataServiceConsumerApiGrantPO grant : grants) {
            result.add(grant.getApiId());
        }
        return result;
    }

    @Override
    public boolean hasGrant(long consumerId, long apiId) {
        return grantMapper.selectCount(new QueryWrapper<DataServiceConsumerApiGrantPO>()
                .eq("consumer_id", consumerId).eq("api_id", apiId)) > 0;
    }

    @Override
    public boolean hasAnyGrantForApiInProject(long apiId, long projectCode) {
        List<DataServiceConsumerApiGrantPO> grants = grantMapper.selectList(
                new QueryWrapper<DataServiceConsumerApiGrantPO>().eq("api_id", apiId));
        if (CollectionUtils.isEmpty(grants)) {
            return false;
        }
        List<Long> consumerIds = new ArrayList<>(grants.size());
        for (DataServiceConsumerApiGrantPO grant : grants) {
            consumerIds.add(grant.getConsumerId());
        }
        return mybatisMapper.selectCount(new QueryWrapper<DataServiceConsumerPO>()
                .in("id", consumerIds).eq("project_code", projectCode)) > 0;
    }

    @Override
    public void replaceGrants(long consumerId, List<Long> apiIds) {
        grantMapper.delete(new QueryWrapper<DataServiceConsumerApiGrantPO>().eq("consumer_id", consumerId));
        if (apiIds == null || apiIds.isEmpty()) {
            return;
        }
        Set<Long> unique = new HashSet<>(apiIds);
        Date now = new Date();
        for (Long apiId : unique) {
            DataServiceConsumerApiGrantPO grant = new DataServiceConsumerApiGrantPO();
            grant.setConsumerId(consumerId);
            grant.setApiId(apiId);
            grant.setCreateTime(now);
            grantMapper.insert(grant);
        }
    }

    @Override
    public void deleteGrants(long consumerId) {
        grantMapper.delete(new QueryWrapper<DataServiceConsumerApiGrantPO>().eq("consumer_id", consumerId));
    }

    @Override
    public void deleteGrantsByApiId(long apiId) {
        grantMapper.delete(new QueryWrapper<DataServiceConsumerApiGrantPO>().eq("api_id", apiId));
    }
}
