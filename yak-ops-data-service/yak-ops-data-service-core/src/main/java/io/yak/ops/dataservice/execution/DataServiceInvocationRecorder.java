package io.yak.ops.dataservice.execution;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;
import io.yak.ops.dataservice.access.AccessContext;
import io.yak.ops.dataservice.service.DataServiceAlertService;

import java.util.Date;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Persists bounded, sanitized invocation audit evidence; it does not own runtime truth. */
@Component
@RequiredArgsConstructor
public class DataServiceInvocationRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(DataServiceInvocationRecorder.class);

    private final DataServiceCallLogDao callLogDao;
    private final DataServiceAuditSanitizer sanitizer;
    private final DataServiceAlertService alertService;

    public void record(DataServiceApiPO definition, Map<String, String> parameters,
                       String requestId, boolean success, long durationMs, int rowCount,
                       String errorMessage, AccessContext access, Integer httpStatus, String errorCode,
                       String clientIp) {
        AccessContext caller = access == null ? AccessContext.publicAccess() : access;
        Map<String, String> safe = sanitizer.sanitize(parameters);
        DataServiceCallLogPO log = new DataServiceCallLogPO();
        log.setProjectCode(definition.getProjectCode());
        log.setApiId(definition.getId());
        log.setServiceName(definition.getName());
        log.setServicePath(definition.getPath());
        log.setRequestId(limit(requestId, 64));
        log.setCallerType(caller.getCallerType());
        log.setApiKeyId(caller.getApiKeyId());
        log.setApiKeyName(caller.getApiKeyName());
        log.setApiKeyPrefix(caller.getApiKeyPrefix());
        log.setConsumerId(caller.getConsumerId());
        log.setClientIp(limit(clientIp, 64));
        log.setParamsJson(limit(JSONUtils.toJsonString(safe), 4000));
        log.setSuccess(success);
        log.setHttpStatus(httpStatus);
        log.setErrorCode(limit(errorCode, 32));
        log.setDurationMs(durationMs);
        log.setRowCount(rowCount);
        log.setErrorMessage(limit(errorMessage, 1000));
        log.setCreateTime(new Date());
        callLogDao.insert(log);
        if (!"CONSOLE".equalsIgnoreCase(caller.getCallerType())) {
            try {
                alertService.evaluate(definition);
            } catch (RuntimeException exception) {
                LOG.warn("Data Service alert evaluation skipped: apiId={}, cause={}",
                        definition.getId(), exception.getMessage());
            }
        }
    }

    private String limit(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
