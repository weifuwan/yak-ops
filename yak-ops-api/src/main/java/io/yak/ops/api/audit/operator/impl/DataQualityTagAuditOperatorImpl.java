package io.yak.ops.api.audit.operator.impl;

import io.yak.ops.api.audit.operator.BaseAuditOperator;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.repository.quality.QualityTagDao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Resolves data quality tag audit identities to tag names. */
@Service
public class DataQualityTagAuditOperatorImpl extends BaseAuditOperator {

    @Autowired
    private QualityTagDao qualityTagDao;

    @Override
    protected String getObjectNameFromIdentity(Object identity) {
        Long tagId = toLong(identity);
        if (tagId == -1L) {
            return "";
        }
        QualityTagPO tag = qualityTagDao.queryById(tagId);
        return tag == null ? "" : tag.getTagName();
    }
}
