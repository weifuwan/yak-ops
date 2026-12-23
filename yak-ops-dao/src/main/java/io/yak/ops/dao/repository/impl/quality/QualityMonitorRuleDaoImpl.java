package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.mapper.QualityMonitorRuleMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityMonitorRuleDao;

import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityMonitorRuleDaoImpl extends BaseDao<QualityMonitorRulePO, QualityMonitorRuleMapper>
        implements
            QualityMonitorRuleDao {

    public QualityMonitorRuleDaoImpl(@NonNull QualityMonitorRuleMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityMonitorRulePO> queryByMonitorId(long monitorId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorRulePO>()
                .eq("monitor_id", monitorId)
                .orderByAsc("id"));
    }

    @Override
    public List<QualityMonitorRulePO> queryByMonitorIds(List<Long> monitorIds) {
        if (monitorIds == null || monitorIds.isEmpty()) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityMonitorRulePO>()
                .in("monitor_id", monitorIds));
    }

    @Override
    public int deleteByMonitorId(long monitorId) {
        return mybatisMapper.delete(new QueryWrapper<QualityMonitorRulePO>()
                .eq("monitor_id", monitorId));
    }

    @Override
    public int deleteByRuleId(long projectCode, long ruleId) {
        return mybatisMapper.delete(new QueryWrapper<QualityMonitorRulePO>()
                .eq("project_code", projectCode).eq("rule_id", ruleId));
    }
}
