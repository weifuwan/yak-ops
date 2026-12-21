package io.yak.ops.api.audit.operator.impl;

import io.yak.ops.api.audit.operator.BaseAuditOperator;
import io.yak.ops.dao.entity.QualityMonitorPO;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Resolves data quality monitor audit identities to monitor names. */
@Service
public class DataQualityMonitorAuditOperatorImpl extends BaseAuditOperator {

    @Autowired
    private QualityMonitorDao qualityMonitorDao;

    @Override
    protected String getObjectNameFromIdentity(Object identity) {
        Long monitorId = toLong(identity);
        if (monitorId == -1L) {
            return "";
        }
        QualityMonitorPO monitor = qualityMonitorDao.queryById(monitorId);
        return monitor == null ? "" : monitor.getMonitorName();
    }
}
