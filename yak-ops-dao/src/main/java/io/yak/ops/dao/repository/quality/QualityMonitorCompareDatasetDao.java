package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityMonitorCompareDatasetPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Collection;
import java.util.List;

public interface QualityMonitorCompareDatasetDao extends IDao<QualityMonitorCompareDatasetPO> {

    List<QualityMonitorCompareDatasetPO> queryByMonitorId(long projectCode, long monitorId);

    List<QualityMonitorCompareDatasetPO> queryByMonitorIds(long projectCode, Collection<Long> monitorIds);

    int deleteByMonitorId(long projectCode, long monitorId);
}