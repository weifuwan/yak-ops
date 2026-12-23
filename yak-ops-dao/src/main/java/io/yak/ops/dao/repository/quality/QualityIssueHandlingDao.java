package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface QualityIssueHandlingDao extends IDao<QualityIssueHandlingPO> {

    List<QualityIssueHandlingPO> queryByRuleExecutionId(long projectCode, long ruleExecutionId);

    List<QualityIssueHandlingPO> queryByExecutionId(long projectCode, long executionId);
}
