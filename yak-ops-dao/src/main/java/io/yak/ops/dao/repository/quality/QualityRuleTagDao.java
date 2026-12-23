package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Collection;
import java.util.List;

public interface QualityRuleTagDao extends IDao<QualityRuleTagPO> {

    List<QualityRuleTagPO> queryByRuleIds(long projectCode, Collection<Long> ruleIds);

    int deleteByRuleId(long projectCode, long ruleId);

    int deleteByTagId(long projectCode, long tagId);

    int deleteByRuleIdsAndTagIds(long projectCode, Collection<Long> ruleIds, Collection<Long> tagIds);
}
