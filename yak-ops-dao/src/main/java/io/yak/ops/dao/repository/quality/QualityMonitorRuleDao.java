package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface QualityMonitorRuleDao extends IDao<QualityMonitorRulePO> {

    List<QualityMonitorRulePO> queryByMonitorId(long monitorId);

    long countEnabledByMonitorId(long monitorId);

    int deleteByMonitorId(long monitorId);
}
