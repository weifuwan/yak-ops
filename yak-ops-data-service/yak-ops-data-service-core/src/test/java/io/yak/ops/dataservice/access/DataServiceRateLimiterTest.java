package io.yak.ops.dataservice.access;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.repository.dataservice.DataServiceRateWindowDao;
import io.yak.ops.dataservice.domain.exception.DataServiceCoordinationException;
import io.yak.ops.dataservice.domain.exception.DataServiceRateLimitException;

import org.junit.jupiter.api.Test;

class DataServiceRateLimiterTest {

    @Test
    void throwsRateLimitWhenQuotaExceeded() {
        DataServiceRateWindowDao dao = mock(DataServiceRateWindowDao.class);
        when(dao.tryAcquire(anyLong(), anyLong(), anyInt())).thenReturn(false);
        DataServiceRateLimiter limiter = new DataServiceRateLimiter(dao);
        DataServiceApiKeyPO key = new DataServiceApiKeyPO();
        key.setId(1L);
        key.setName("key");
        key.setRateLimitPerMinute(1);
        assertThrows(DataServiceRateLimitException.class, () -> limiter.acquire(key));
    }

    @Test
    void failsClosedWhenCoordinationStorageIsUnavailable() {
        DataServiceRateWindowDao dao = mock(DataServiceRateWindowDao.class);
        when(dao.tryAcquire(anyLong(), anyLong(), anyInt()))
                .thenThrow(new IllegalStateException("db down"));
        DataServiceRateLimiter limiter = new DataServiceRateLimiter(dao);
        DataServiceApiKeyPO key = new DataServiceApiKeyPO();
        key.setId(1L);
        key.setName("key");
        key.setRateLimitPerMinute(10);
        assertThrows(DataServiceCoordinationException.class, () -> limiter.acquire(key));
    }
}
