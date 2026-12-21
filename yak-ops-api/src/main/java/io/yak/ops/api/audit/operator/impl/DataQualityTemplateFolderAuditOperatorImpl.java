package io.yak.ops.api.audit.operator.impl;

import io.yak.ops.api.audit.operator.BaseAuditOperator;
import io.yak.ops.dao.entity.QualityTemplateFolderPO;
import io.yak.ops.dao.repository.quality.QualityTemplateFolderDao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DataQualityTemplateFolderAuditOperatorImpl extends BaseAuditOperator {

    @Autowired
    private QualityTemplateFolderDao qualityTemplateFolderDao;

    @Override
    protected String getObjectNameFromIdentity(Object identity) {
        Long folderId = toLong(identity);
        if (folderId == -1L) {
            return "";
        }
        QualityTemplateFolderPO folder = qualityTemplateFolderDao.queryById(folderId);
        return folder == null ? "" : folder.getFolderName();
    }
}
