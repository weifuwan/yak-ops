package io.yak.ops.dataservice.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.domain.exception.DataServiceCircuitOpenException;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

class LocalDataServiceRuntimeTest {

    private final LocalDataServiceRuntime runtime = new LocalDataServiceRuntime();

    @Test
    void cachesResultAndInvalidatesWhenRequested() {
        DataServiceApiPO api = api(1L);
        api.setCacheEnabled(true);
        api.setCircuitBreakerEnabled(false);
        AtomicInteger loads = new AtomicInteger();
        DataServiceQueryResponse first = runtime.execute(api, "key-1", () -> {
            loads.incrementAndGet();
            return response();
        });
        DataServiceQueryResponse second = runtime.execute(api, "key-1", () -> {
            loads.incrementAndGet();
            return response();
        });
        assertEquals(1, loads.get());
        assertEquals("ok", first.getRows().get(0).get("v"));
        assertEquals("ok", second.getRows().get(0).get("v"));
        runtime.invalidate(1L);
        runtime.execute(api, "key-1", () -> {
            loads.incrementAndGet();
            return response();
        });
        assertEquals(2, loads.get());
    }

    @Test
    void opensCircuitAfterFailureThreshold() {
        DataServiceApiPO api = api(2L);
        api.setCacheEnabled(false);
        api.setCircuitBreakerEnabled(true);
        api.setCircuitFailureThreshold(1);
        api.setCircuitRecoverySeconds(30);
        assertThrows(IllegalStateException.class,
                () -> runtime.execute(api, "key", () -> {
                    throw new IllegalStateException("boom");
                }));
        assertThrows(DataServiceCircuitOpenException.class,
                () -> runtime.execute(api, "key", LocalDataServiceRuntimeTest::response));
    }

    private DataServiceApiPO api(long id) {
        DataServiceApiPO api = new DataServiceApiPO();
        api.setId(id);
        api.setMaxRows(100);
        api.setCacheTtlSeconds(60);
        api.setCacheMaxEntries(20);
        return api;
    }

    private static DataServiceQueryResponse response() {
        DataServiceQueryResponse response = new DataServiceQueryResponse();
        response.setColumns(Collections.singletonList("v"));
        response.setRows(Collections.singletonList(Collections.<String, Object>singletonMap("v", "ok")));
        response.setRowCount(1);
        return response;
    }
}
