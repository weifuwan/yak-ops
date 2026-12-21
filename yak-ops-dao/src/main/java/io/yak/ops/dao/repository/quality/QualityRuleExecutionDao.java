package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface QualityRuleExecutionDao extends IDao<QualityRuleExecutionPO> {

    List<QualityRuleExecutionPO> queryByExecutionId(long executionId);

    int deleteByExecutionId(long executionId);
}
