package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Collection;
import java.util.List;

public interface QualityTagDao extends IDao<QualityTagPO> {

    List<QualityTagPO> queryByProjectCode(long projectCode);

    QualityTagPO queryByIdAndProjectCode(long id, long projectCode);

    QualityTagPO queryByName(long projectCode, String tagName);

    List<QualityTagPO> queryByIdsAndProjectCode(Collection<Long> ids, long projectCode);

    boolean deleteByIdAndProjectCode(long id, long projectCode);
}
