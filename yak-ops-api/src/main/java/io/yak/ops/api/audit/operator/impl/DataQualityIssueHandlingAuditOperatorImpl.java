package io.yak.ops.api.audit.operator.impl;

import io.yak.ops.api.audit.operator.BaseAuditOperator;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Resolves data quality issue handling audit identities to rule execution names. */
@Service
public class DataQualityIssueHandlingAuditOperatorImpl extends BaseAuditOperator {

    @Autowired
    private QualityRuleExecutionDao qualityRuleExecutionDao;

    @Override
    protected String getObjectNameFromIdentity(Object identity) {
        Long ruleExecutionId = toLong(identity);
        if (ruleExecutionId == -1L) {
            return "";
        }
        QualityRuleExecutionPO row = qualityRuleExecutionDao.queryById(ruleExecutionId);
        return row == null ? "" : row.getRuleName();
    }
}
