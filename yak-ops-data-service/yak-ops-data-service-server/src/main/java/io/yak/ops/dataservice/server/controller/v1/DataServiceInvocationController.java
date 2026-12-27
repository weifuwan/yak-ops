package io.yak.ops.dataservice.server.controller.v1;

import io.yak.ops.api.controller.BaseController;
import io.yak.ops.api.utils.Result;
import io.yak.ops.dataservice.access.DataServiceClientIpResolver;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.execution.DataServiceInvoker;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

/** Public Data Service invocation plane; does not use Yak user login or Project headers. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/data-service")
public class DataServiceInvocationController extends BaseController {

    private static final String RUNTIME_PREFIX = "/api/v1/data-service/runtime";

    private final DataServiceInvoker invoker;
    private final DataServiceClientIpResolver clientIpResolver;

    @RequestMapping(value = "/runtime/**", method = {RequestMethod.GET, RequestMethod.POST})
    public Result<DataServiceQueryResponse> invoke(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestHeader(value = "X-API-Key", required = false) String apiKey,
            @RequestParam Map<String, String> parameters,
            @RequestBody(required = false) Map<String, Object> body) {
        String servicePath = extractServicePath(request);
        String clientIp = clientIpResolver.resolve(
                request.getRemoteAddr(),
                request.getHeader("X-Forwarded-For"),
                request.getHeader("X-Real-IP"));
        DataServiceQueryResponse result = invoker.invoke(
                servicePath, mergeParameters(parameters, body), apiKey, clientIp);
        if (result.getRequestId() != null) {
            response.setHeader("X-Request-Id", result.getRequestId());
        }
        return Result.success(result);
    }

    private Map<String, String> mergeParameters(Map<String, String> query,
                                                Map<String, Object> body) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (query != null) {
            merged.putAll(query);
        }
        if (body != null) {
            for (Map.Entry<String, Object> entry : body.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                Object value = entry.getValue();
                if (value instanceof Collection) {
                    StringBuilder joined = new StringBuilder();
                    for (Object item : (Collection<?>) value) {
                        if (item == null) {
                            continue;
                        }
                        if (joined.length() > 0) {
                            joined.append(',');
                        }
                        joined.append(item);
                    }
                    merged.put(entry.getKey(), joined.toString());
                } else {
                    merged.put(entry.getKey(), String.valueOf(value));
                }
            }
        }
        return merged;
    }

    private String extractServicePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = uri.startsWith(contextPath) ? uri.substring(contextPath.length()) : uri;
        if (!path.startsWith(RUNTIME_PREFIX)) {
            throw new IllegalArgumentException("数据服务调用路径无效");
        }
        String servicePath = path.substring(RUNTIME_PREFIX.length());
        return invoker.normalizePath(servicePath);
    }
}
