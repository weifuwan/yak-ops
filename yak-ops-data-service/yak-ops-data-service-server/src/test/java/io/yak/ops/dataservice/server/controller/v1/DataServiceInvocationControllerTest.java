package io.yak.ops.dataservice.server.controller.v1;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.yak.ops.api.utils.Result;
import io.yak.ops.dataservice.access.DataServiceClientIpResolver;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.execution.DataServiceInvoker;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collections;
import java.util.Map;

class DataServiceInvocationControllerTest {

    @Test
    void extractsNestedRuntimePathAndDelegatesInvocation() {
        DataServiceInvoker invoker =
                new DataServiceInvoker(null, null, null, null, null, null, null, null, null, null) {
            @Override
            public String normalizePath(String path) {
                return path;
            }

            @Override
            public DataServiceQueryResponse invoke(String servicePath, Map<String, String> parameters,
                                                   String rawApiKey, String clientIp) {
                assertEquals("/order/query", servicePath);
                assertEquals("secret", rawApiKey);
                assertEquals("10.0.0.1", clientIp);
                DataServiceQueryResponse response = new DataServiceQueryResponse();
                response.setRowCount(1);
                response.setRequestId("req-test-1");
                return response;
            }
        };
        DataServiceClientIpResolver resolver = new DataServiceClientIpResolver("");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/yak-ops/api/v1/data-service/runtime/order/query");
        request.setContextPath("/yak-ops");
        request.setRemoteAddr("10.0.0.1");

        MockHttpServletResponse response = new MockHttpServletResponse();
        DataServiceInvocationController controller = new DataServiceInvocationController(invoker, resolver);
        Result<DataServiceQueryResponse> result = controller.invoke(
                request, response, "secret", Collections.singletonMap("id", "1"), null);
        assertEquals(0, result.getCode());
        assertEquals(1, result.getData().getRowCount());
        assertEquals("req-test-1", response.getHeader("X-Request-Id"));
    }

    @Test
    void mergesJsonBodyParametersOverQueryParameters() {
        DataServiceInvoker invoker =
                new DataServiceInvoker(null, null, null, null, null, null, null, null, null, null) {
                    @Override
                    public String normalizePath(String path) {
                        return path;
                    }

                    @Override
                    public DataServiceQueryResponse invoke(String servicePath, Map<String, String> parameters,
                                                           String rawApiKey, String clientIp) {
                        assertEquals("1", parameters.get("id"));
                        assertEquals("body-name", parameters.get("name"));
                        assertEquals("a,b", parameters.get("ids"));
                        return new DataServiceQueryResponse();
                    }
                };
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/yak-ops/api/v1/data-service/runtime/order/body");
        request.setContextPath("/yak-ops");
        request.setRemoteAddr("10.0.0.2");

        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("name", "body-name");
        body.put("ids", java.util.Arrays.asList("a", "b"));
        body.put("ignored", null);
        Result<DataServiceQueryResponse> result = new DataServiceInvocationController(
                invoker, new DataServiceClientIpResolver("")).invoke(
                request, new MockHttpServletResponse(), null,
                Collections.singletonMap("id", "1"), body);
        assertEquals(0, result.getCode());
    }
}
