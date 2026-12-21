package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityMonitorSettingPO;
import io.yak.ops.dao.repository.IDao;

public interface QualityMonitorSettingDao extends IDao<QualityMonitorSettingPO> {

    QualityMonitorSettingPO queryByMonitorId(long monitorId);

    boolean deleteByMonitorId(long monitorId);
}
