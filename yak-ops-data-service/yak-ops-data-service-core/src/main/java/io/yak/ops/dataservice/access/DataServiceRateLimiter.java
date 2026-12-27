package io.yak.ops.dataservice.access;

import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.repository.dataservice.DataServiceRateWindowDao;
import io.yak.ops.dataservice.domain.exception.DataServiceCoordinationException;
import io.yak.ops.dataservice.domain.exception.DataServiceRateLimitException;

import java.time.Clock;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Cluster-wide per-key fixed-window limiter backed by shared persistence. */
@Component
public class DataServiceRateLimiter {

    private final DataServiceRateWindowDao repository;
    private final Clock clock;

    @Autowired
    public DataServiceRateLimiter(DataServiceRateWindowDao repository) {
        this(repository, Clock.systemUTC());
    }

    DataServiceRateLimiter(DataServiceRateWindowDao repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void acquire(DataServiceApiKeyPO key) {
        if (key == null || key.getId() == null || key.getId() <= 0L) {
            throw new IllegalArgumentException("API Key ID 必须大于 0");
        }
        int limit = key.getRateLimitPerMinute() == null ? 60 : key.getRateLimitPerMinute();
        if (limit <= 0) {
            throw new IllegalArgumentException("API Key 每分钟限流必须大于 0");
        }
        long minute = clock.instant().getEpochSecond() / 60L;
        boolean admitted;
        try {
            admitted = repository.tryAcquire(key.getId(), minute, limit);
        } catch (RuntimeException exception) {
            throw new DataServiceCoordinationException("数据服务全局限流状态不可用", exception);
        }
        if (!admitted) {
            throw new DataServiceRateLimitException(
                    "API Key 已超过每分钟 " + limit + " 次调用限制",
                    key.getId(), key.getName(), key.getKeyPrefix());
        }
    }

    public void invalidate(Long keyId) {
        if (keyId == null || keyId <= 0L) {
            return;
        }
        repository.deleteForKey(keyId);
    }
}