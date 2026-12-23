package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface QualityMonitorRuleDao extends IDao<QualityMonitorRulePO> {

    List<QualityMonitorRulePO> queryByMonitorId(long monitorId);

    List<QualityMonitorRulePO> queryByMonitorIds(List<Long> monitorIds);

    int deleteByMonitorId(long monitorId);

    int deleteByRuleId(long projectCode, long ruleId);
}
