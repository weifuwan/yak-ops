package io.yak.ops.dataservice.execution;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceMaskPolicyDao;
import io.yak.ops.dataservice.access.AccessContext;
import io.yak.ops.dataservice.access.DataServiceAuthorizer;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.domain.exception.DataServiceCircuitOpenException;
import io.yak.ops.dataservice.domain.exception.DataServiceCoordinationException;
import io.yak.ops.dataservice.domain.exception.DataServiceForbiddenException;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.domain.exception.DataServiceRateLimitException;
import io.yak.ops.dataservice.domain.exception.DataServiceUnauthorizedException;
import io.yak.ops.dataservice.runtime.LocalDataServiceRuntime;
import io.yak.ops.dataservice.service.DataServiceDocumentationService;

import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Orchestrates one public or console Data Service invocation. */
@Component
@RequiredArgsConstructor
public class DataServiceInvoker {

    private static final Logger LOG = LoggerFactory.getLogger(DataServiceInvoker.class);
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final DataServiceApiDao apiDao;
    private final DataServiceAuthorizer authorizer;
    private final DataServiceSqlCompiler compiler;
    private final DataServiceParameterBinder parameterBinder;
    private final DataServiceFilterProcessor filterProcessor;
    private final DataServiceMaskPolicyDao maskPolicyDao;
    private final DataServiceQueryExecutor queryExecutor;
    private final LocalDataServiceRuntime runtime;
    private final DataServiceInvocationRecorder recorder;
    private final DataServiceDocumentationService documentationService;

    public DataServiceQueryResponse test(long projectCode, long apiId, Map<String, String> parameters) {
        DataServiceApiPO definition = requireApi(projectCode, apiId);
        DataServiceQueryResponse response = execute(
                definition, parameters, AccessContext.console(), false, newRequestId(), null);
        try {
            documentationService.syncResponseFields(projectCode, apiId,
                    response.getColumns(), response.getColumnTypes());
        } catch (RuntimeException exception) {
            LOG.warn("Data Service response schema sync failed: apiId={}, cause={}",
                    apiId, safeMessage(exception));
        }
        return response;
    }

    public DataServiceQueryResponse invoke(String servicePath, Map<String, String> parameters,
                                           String rawApiKey, String clientIp) {
        String path = normalizePath(servicePath);
        String requestId = newRequestId();
        DataServiceApiPO definition = apiDao.queryPublishedByPath(path);
        if (definition == null) {
            DataServiceApiPO existing = apiDao.queryByPath(path);
            DataServiceNotFoundException exception = new DataServiceNotFoundException(
                    notFoundMessage(existing, path));
            if (existing != null) {
                auditFailure(existing, parameters, requestId, 0L, exception,
                        AccessContext.publicAccess(), clientIp);
            }
            throw exception;
        }
        if (!Boolean.TRUE.equals(definition.getEnabled())) {
            DataServiceNotFoundException exception =
                    new DataServiceNotFoundException("数据服务已下线：" + path);
            auditFailure(definition, parameters, requestId, 0L, exception,
                    AccessContext.publicAccess(), clientIp);
            throw exception;
        }
        AccessContext access;
        try {
            access = authorizer.authorize(definition, rawApiKey, clientIp);
        } catch (DataServiceForbiddenException exception) {
            auditFailure(definition, parameters, requestId, 0L, exception,
                    AccessContext.publicAccess(), clientIp);
            throw exception;
        } catch (DataServiceUnauthorizedException | DataServiceRateLimitException
                | DataServiceCoordinationException exception) {
            auditFailure(definition, parameters, requestId, 0L, exception,
                    AccessContext.rejectedApiKey(), clientIp);
            throw exception;
        }
        return execute(definition, parameters, access, true, requestId, clientIp);
    }

    private String notFoundMessage(DataServiceApiPO existing, String path) {
        if (existing == null) {
            return "数据服务不存在：" + path;
        }
        if (existing.getPublishedVersionId() == null) {
            return "数据服务尚未发布：" + path;
        }
        if (!Boolean.TRUE.equals(existing.getEnabled())) {
            return "数据服务已下线：" + path;
        }
        return "数据服务不存在：" + path;
    }

    public DataServiceApiPO requireApi(long projectCode, long apiId) {
        DataServiceApiPO definition = apiDao.queryByIdAndProject(apiId, projectCode);
        if (definition == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return definition;
    }

    private DataServiceQueryResponse execute(DataServiceApiPO definition, Map<String, String> parameters,
                                             AccessContext access, boolean resilient, String requestId,
                                             String clientIp) {
        long started = System.nanoTime();
        try {
            DataServiceFilterConfig filterConfig = filterProcessor.parse(definition.getFilterConfigJson());
            Map<Long, DataServiceMaskPolicyPO> maskPolicies = resolveMaskPolicies(
                    definition.getProjectCode(), filterConfig);
            Map<String, String> filteredParameters = filterProcessor.applyRequest(filterConfig, parameters);
            DataServicePagination pagination = pagination(definition, filteredParameters);
            Map<String, String> sqlParameters = sqlParameters(filteredParameters, pagination != null);
            Map<String, Object> resolvedParameters = parameterBinder.resolve(definition, sqlParameters);
            DataServiceSqlCompiler.CompiledSql compiled = compiler.compile(
                    definition.getSqlText(), resolvedParameters);
            DataServiceQueryResponse response;
            if (resilient) {
                List<Object> bindings = new ArrayList<>(compiled.getParameters());
                if (pagination != null) {
                    bindings.add("__yak_page_num=" + pagination.getPageNum());
                    bindings.add("__yak_page_size=" + pagination.getPageSize());
                    bindings.add("__yak_return_total=" + pagination.isReturnTotalNum());
                }
                String cacheKey = cacheKey(namespace(definition), compiled.getSql(), bindings);
                response = runtime.execute(definition, cacheKey,
                        () -> queryExecutor.execute(definition, compiled, pagination));
            } else {
                response = queryExecutor.execute(definition, compiled, pagination);
            }
            response = filterProcessor.applyResponse(filterConfig, response, maskPolicies);
            response.setRequestId(requestId);
            auditSuccess(definition, parameters, requestId, response.getDurationMs(),
                    response.getRowCount(), access, clientIp);
            return response;
        } catch (RuntimeException exception) {
            auditFailure(definition, parameters, requestId, elapsedMs(started), exception, access,
                    clientIp);
            throw exception;
        }
    }

    private void auditSuccess(DataServiceApiPO definition, Map<String, String> parameters,
                              String requestId, long durationMs, int rowCount, AccessContext access,
                              String clientIp) {
        record(definition, parameters, requestId, true, durationMs, rowCount, null, access, 200, null,
                clientIp);
    }

    private void auditFailure(DataServiceApiPO definition, Map<String, String> parameters,
                              String requestId, long durationMs, RuntimeException exception,
                              AccessContext access, String clientIp) {
        record(definition, parameters, requestId, false, durationMs, 0, safeMessage(exception),
                access, httpStatus(exception), errorCode(exception), clientIp);
    }

    private void record(DataServiceApiPO definition, Map<String, String> parameters, String requestId,
                        boolean success, long durationMs, int rowCount, String errorMessage,
                        AccessContext access, Integer httpStatus, String errorCode, String clientIp) {
        try {
            recorder.record(definition, parameters, requestId, success, durationMs, rowCount,
                    errorMessage, access, httpStatus, errorCode, clientIp);
        } catch (RuntimeException auditFailure) {
            LOG.warn("Data Service invocation audit failed: apiId={}, success={}, cause={}",
                    definition.getId(), success, safeMessage(auditFailure));
        }
    }

    private int httpStatus(Throwable exception) {
        if (exception instanceof DataServiceNotFoundException) {
            return 404;
        }
        if (exception instanceof DataServiceUnauthorizedException) {
            return 401;
        }
        if (exception instanceof DataServiceForbiddenException) {
            return 403;
        }
        if (exception instanceof DataServiceRateLimitException) {
            return 429;
        }
        if (exception instanceof DataServiceCircuitOpenException
                || exception instanceof DataServiceCoordinationException) {
            return 503;
        }
        if (exception instanceof IllegalArgumentException) {
            return 400;
        }
        return 500;
    }

    private String errorCode(Throwable exception) {
        if (exception instanceof DataServiceNotFoundException) {
            return "404";
        }
        if (exception instanceof DataServiceUnauthorizedException) {
            return "401";
        }
        if (exception instanceof DataServiceForbiddenException) {
            return "403";
        }
        if (exception instanceof DataServiceRateLimitException) {
            return "429";
        }
        if (exception instanceof DataServiceCircuitOpenException
                || exception instanceof DataServiceCoordinationException) {
            return "503";
        }
        if (exception instanceof IllegalArgumentException) {
            return "10001";
        }
        return "500";
    }

    private Map<Long, DataServiceMaskPolicyPO> resolveMaskPolicies(
                                                                   Long projectCode,
                                                                   DataServiceFilterConfig filterConfig) {
        if (projectCode == null || filterConfig == null || filterConfig.getResponse() == null
                || filterConfig.getResponse().getMasks() == null) {
            return Collections.emptyMap();
        }
        boolean needed = false;
        for (DataServiceFilterConfig.MaskRule mask : filterConfig.getResponse().getMasks()) {
            if (mask != null && mask.getPolicyId() != null) {
                needed = true;
                break;
            }
        }
        if (!needed) {
            return Collections.emptyMap();
        }
        List<DataServiceMaskPolicyPO> rows = maskPolicyDao.queryByProject(projectCode);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, DataServiceMaskPolicyPO> result = new LinkedHashMap<>();
        for (DataServiceMaskPolicyPO row : rows) {
            if (row != null && row.getId() != null) {
                result.put(row.getId(), row);
            }
        }
        return result;
    }

    private String newRequestId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String namespace(DataServiceApiPO definition) {
        return "api=" + definition.getId()
                + "|source=" + StringUtils.defaultString(definition.getSourceType()) + ':'
                + StringUtils.defaultString(definition.getSourceRef())
                + "|revision=" + definition.getSourceRevisionId() + ':' + definition.getSourceRevisionNo()
                + "|generation=" + definition.getRuntimeGeneration()
                + "|maxRows=" + definition.getMaxRows()
                + "|pagination=" + definition.getPaginationEnabled()
                + "|cache=" + definition.getCacheEnabled() + ':'
                + definition.getCacheTtlSeconds() + ':' + definition.getCacheMaxEntries();
    }

    String cacheKey(String namespace, String compiledSql, List<Object> bindings) {
        StringBuilder raw = new StringBuilder(StringUtils.defaultString(namespace))
                .append('\u001d')
                .append(StringUtils.defaultString(compiledSql))
                .append('\u001f');
        if (bindings != null) {
            for (Object value : bindings) {
                raw.append(value == null ? "<null>" : value.getClass().getName() + ':' + value)
                        .append('\u001e');
            }
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(raw.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                String part = Integer.toHexString(b & 0xff);
                if (part.length() == 1) {
                    hex.append('0');
                }
                hex.append(part);
            }
            return hex.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("无法生成数据服务缓存 Key", exception);
        }
    }

    private DataServicePagination pagination(DataServiceApiPO definition, Map<String, String> parameters) {
        if (!Boolean.TRUE.equals(definition.getPaginationEnabled())) {
            return null;
        }
        Map<String, String> values = parameters == null ? Collections.<String, String>emptyMap() : parameters;
        int pageNum = positiveInt(values.get("pageNum"), 1, "pageNum");
        int maxRows = definition.getMaxRows() == null ? 1000 : definition.getMaxRows();
        int pageSize = positiveInt(values.get("pageSize"), Math.min(DEFAULT_PAGE_SIZE, maxRows), "pageSize");
        if (pageSize > maxRows) {
            throw new IllegalArgumentException("pageSize 不能超过服务最大返回行数 " + maxRows);
        }
        boolean returnTotal = booleanValue(values.get("returnTotalNum"), true, "returnTotalNum");
        long offset = (long) (pageNum - 1) * pageSize;
        return new DataServicePagination(pageNum, pageSize, returnTotal, offset);
    }

    private Map<String, String> sqlParameters(Map<String, String> parameters, boolean paginationEnabled) {
        if (parameters == null || parameters.isEmpty()) {
            return Collections.emptyMap();
        }
        if (!paginationEnabled) {
            return parameters;
        }
        Map<String, String> result = new LinkedHashMap<>(parameters);
        result.remove("pageNum");
        result.remove("pageSize");
        result.remove("returnTotalNum");
        return result;
    }

    private int positiveInt(String raw, int fallback, String name) {
        if (StringUtils.isBlank(raw)) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value <= 0) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " 必须是大于 0 的整数");
        }
    }

    private boolean booleanValue(String raw, boolean fallback, String name) {
        if (StringUtils.isBlank(raw)) {
            return fallback;
        }
        if ("true".equalsIgnoreCase(raw) || "1".equals(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw) || "0".equals(raw)) {
            return false;
        }
        throw new IllegalArgumentException(name + " 必须是 true/false 或 1/0");
    }

    public String normalizePath(String path) {
        if (StringUtils.isBlank(path)) {
            throw new IllegalArgumentException("服务路径不能为空");
        }
        String value = path.trim();
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        value = value.replaceAll("/{2,}", "/");
        if (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        if (!value.matches("/[A-Za-z0-9._~/-]+")) {
            throw new IllegalArgumentException("服务路径仅支持字母、数字、-、_、. 和 /：" + value);
        }
        return value;
    }

    private long elapsedMs(long started) {
        return Math.max(0L, (System.nanoTime() - started) / 1_000_000L);
    }

    private String safeMessage(Throwable throwable) {
        String message = throwable == null ? null : throwable.getMessage();
        return StringUtils.isNotBlank(message) ? message : "数据服务调用失败";
    }
}
