package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceAlertRulePO;
import io.yak.ops.dao.mapper.DataServiceAlertRuleMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceAlertRuleDao;

import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;

import lombok.NonNull;

@Repository
public class DataServiceAlertRuleDaoImpl extends BaseDao<DataServiceAlertRulePO, DataServiceAlertRuleMapper>
        implements DataServiceAlertRuleDao {

    public DataServiceAlertRuleDaoImpl(@NonNull DataServiceAlertRuleMapper mapper) {
        super(mapper);
    }

    @Override
    public List<DataServiceAlertRulePO> queryByApi(long projectCode, long apiId) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceAlertRulePO>()
                .eq("project_code", projectCode).eq("api_id", apiId)
                .orderByDesc("create_time", "id"));
    }

    @Override
    public List<DataServiceAlertRulePO> queryEnabledByApi(long projectCode, long apiId) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceAlertRulePO>()
                .eq("project_code", projectCode).eq("api_id", apiId).eq("enabled", true)
                .orderByAsc("id"));
    }

    @Override
    public DataServiceAlertRulePO queryByIdAndApi(long id, long apiId) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceAlertRulePO>()
                .eq("id", id).eq("api_id", apiId));
    }

    @Override
    public int markTriggeredIfReady(long id, Date now, Date cooldownCutoff) {
        return mybatisMapper.update(null, new UpdateWrapper<DataServiceAlertRulePO>()
                .eq("id", id).eq("enabled", true)
                .and(wrapper -> wrapper.isNull("last_triggered_at")
                        .or().le("last_triggered_at", cooldownCutoff))
                .set("last_triggered_at", now)
                .set("update_time", now));
    }

    @Override
    public int deleteByApiId(long apiId) {
        return mybatisMapper.delete(new QueryWrapper<DataServiceAlertRulePO>().eq("api_id", apiId));
    }
}
