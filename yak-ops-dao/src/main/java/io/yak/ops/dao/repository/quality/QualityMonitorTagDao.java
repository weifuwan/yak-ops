package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Collection;
import java.util.List;

public interface QualityMonitorTagDao extends IDao<QualityMonitorTagPO> {

    List<QualityMonitorTagPO> queryByMonitorIds(long projectCode, Collection<Long> monitorIds);

    int deleteByMonitorId(long projectCode, long monitorId);

    int deleteByTagId(long projectCode, long tagId);

    int deleteByMonitorIdsAndTagIds(long projectCode, Collection<Long> monitorIds, Collection<Long> tagIds);
}
