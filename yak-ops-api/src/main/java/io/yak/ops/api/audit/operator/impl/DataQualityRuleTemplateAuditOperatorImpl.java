package io.yak.ops.api.audit.operator.impl;

import io.yak.ops.api.audit.operator.BaseAuditOperator;
import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.repository.quality.QualityRuleTemplateDao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DataQualityRuleTemplateAuditOperatorImpl extends BaseAuditOperator {

    @Autowired
    private QualityRuleTemplateDao qualityRuleTemplateDao;

    @Override
    protected String getObjectNameFromIdentity(Object identity) {
        Long templateId = toLong(identity);
        if (templateId == -1L) {
            return "";
        }
        QualityRuleTemplatePO template = qualityRuleTemplateDao.queryById(templateId);
        return template == null ? "" : template.getTemplateName();
    }
}
