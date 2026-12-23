package io.yak.ops.api.audit.operator.impl;

import io.yak.ops.api.audit.operator.BaseAuditOperator;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.repository.quality.QualityRuleDao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Resolves data quality rule audit identities to rule names. */
@Service
public class DataQualityRuleAuditOperatorImpl extends BaseAuditOperator {

    @Autowired
    private QualityRuleDao qualityRuleDao;

    @Override
    protected String getObjectNameFromIdentity(Object identity) {
        Long ruleId = toLong(identity);
        if (ruleId == -1L) {
            return "";
        }
        QualityRulePO rule = qualityRuleDao.queryById(ruleId);
        return rule == null ? "" : rule.getRuleName();
    }
}
