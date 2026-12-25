package io.yak.ops.dataservice.runtime;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.dataservice.domain.exception.DataServiceCircuitOpenException;
import io.yak.ops.dataservice.execution.DataServicePagination;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/** Single-node result cache, circuit breaker and local resilience metrics. */
@Component
public class LocalDataServiceRuntime {

    public static final int DEFAULT_P95_SAMPLE_SIZE = 256;

    private final ConcurrentHashMap<Long, RuntimeState> states = new ConcurrentHashMap<>();

    public DataServiceQueryResponse execute(DataServiceApiPO definition, String cacheKey,
                                            Supplier<DataServiceQueryResponse> loader) {
        if (definition == null || definition.getId() == null) {
            throw new IllegalArgumentException("数据服务 Runtime 缺少 API ID");
        }
        RuntimeState state = states.computeIfAbsent(definition.getId(), ignored -> new RuntimeState());
        state.ensurePolicy(definition);
        if (!Boolean.TRUE.equals(definition.getCacheEnabled())) {
            return executeProtected(state, definition, loader);
        }
        long started = System.nanoTime();
        DataServiceQueryResponse cached = state.cache.getIfPresent(cacheKey);
        if (cached != null) {
            long duration = elapsedMs(started);
            state.metrics.recordSuccess(duration, true, new Date());
            return cached.copyWithDuration(duration);
        }
        DataServiceQueryResponse response = executeProtected(state, definition, loader);
        state.cache.put(cacheKey, response);
        return response;
    }

    public void invalidate(Long apiId) {
        if (apiId == null) {
            return;
        }
        RuntimeState state = states.get(apiId);
        if (state != null) {
            state.invalidate();
        }
    }

    public void remove(Long apiId) {
        if (apiId != null) {
            states.remove(apiId);
        }
    }

    public DataServiceRuntimeStatusVO snapshot(Long apiId, DataServiceApiPO definition) {
        if (apiId == null) {
            throw new IllegalArgumentException("数据服务 Runtime 缺少 API ID");
        }
        RuntimeState state = states.computeIfAbsent(apiId, ignored -> new RuntimeState());
        state.ensurePolicy(definition);
        return state.localSnapshot(apiId, definition);
    }

    private DataServiceQueryResponse executeProtected(RuntimeState state, DataServiceApiPO definition,
                                                     Supplier<DataServiceQueryResponse> loader) {
        CircuitDecision decision = state.circuit.beforeCall(definition, new Date());
        if (!decision.allowed) {
            state.metrics.recordCircuitRejected(new Date());
            throw new DataServiceCircuitOpenException(
                    "数据服务下游暂时不可用，熔断保护中，请在 " + decision.retryAfterSeconds + " 秒后重试");
        }
        long started = System.nanoTime();
        try {
            DataServiceQueryResponse response = loader.get();
            long duration = elapsedMs(started);
            state.circuit.onSuccess();
            state.metrics.recordSuccess(duration, false, new Date());
            return response.copyWithDuration(duration);
        } catch (RuntimeException exception) {
            long duration = elapsedMs(started);
            state.circuit.onFailure(definition, new Date());
            state.metrics.recordFailure(duration, new Date());
            throw exception;
        }
    }

    private long elapsedMs(long started) {
        return Math.max(0L, (System.nanoTime() - started) / 1_000_000L);
    }

    private static final class RuntimeState {

        private volatile boolean cacheEnabled;
        private volatile int cacheTtlSeconds = 60;
        private volatile int cacheMaxEntries = 200;
        private volatile boolean circuitEnabled;
        private volatile int failureThreshold = 5;
        private volatile int recoverySeconds = 30;
        private volatile Cache<String, DataServiceQueryResponse> cache;
        private final CircuitBreaker circuit = new CircuitBreaker();
        private final LocalMetrics metrics = new LocalMetrics();

        synchronized void ensurePolicy(DataServiceApiPO definition) {
            boolean nextCacheEnabled = Boolean.TRUE.equals(definition.getCacheEnabled());
            int nextTtl = value(definition.getCacheTtlSeconds(), 60);
            int nextMax = value(definition.getCacheMaxEntries(), 200);
            boolean nextCircuitEnabled = Boolean.TRUE.equals(definition.getCircuitBreakerEnabled());
            int nextThreshold = value(definition.getCircuitFailureThreshold(), 5);
            int nextRecovery = value(definition.getCircuitRecoverySeconds(), 30);
            boolean policyChanged = cacheEnabled != nextCacheEnabled
                    || cacheTtlSeconds != nextTtl
                    || cacheMaxEntries != nextMax
                    || circuitEnabled != nextCircuitEnabled
                    || failureThreshold != nextThreshold
                    || recoverySeconds != nextRecovery;
            boolean circuitChanged = circuitEnabled != nextCircuitEnabled
                    || failureThreshold != nextThreshold
                    || recoverySeconds != nextRecovery;
            cacheEnabled = nextCacheEnabled;
            cacheTtlSeconds = nextTtl;
            cacheMaxEntries = nextMax;
            circuitEnabled = nextCircuitEnabled;
            failureThreshold = nextThreshold;
            recoverySeconds = nextRecovery;
            if (policyChanged || cache == null) {
                if (cache != null) {
                    cache.invalidateAll();
                }
                cache = CacheBuilder.newBuilder()
                        .maximumSize(nextMax)
                        .expireAfterWrite(nextTtl, TimeUnit.SECONDS)
                        .build();
            }
            if (circuitChanged) {
                circuit.reset();
            }
        }

        synchronized void invalidate() {
            if (cache != null) {
                cache.invalidateAll();
            }
            circuit.reset();
        }

        DataServiceRuntimeStatusVO localSnapshot(Long apiId, DataServiceApiPO definition) {
            DataServiceRuntimeStatusVO vo = new DataServiceRuntimeStatusVO();
            vo.setApiId(apiId);
            vo.setCacheEnabled(Boolean.TRUE.equals(definition.getCacheEnabled()));
            vo.setCacheTtlSeconds(value(definition.getCacheTtlSeconds(), 60));
            vo.setCacheMaxEntries(value(definition.getCacheMaxEntries(), 200));
            vo.setCacheEntries(cache == null ? 0L : cache.size());
            vo.setCircuitBreakerEnabled(Boolean.TRUE.equals(definition.getCircuitBreakerEnabled()));
            vo.setFailureThreshold(value(definition.getCircuitFailureThreshold(), 5));
            vo.setRecoverySeconds(value(definition.getCircuitRecoverySeconds(), 30));
            CircuitSnapshot breaker = circuit.snapshot(definition, new Date());
            vo.setCircuitState(breaker.state);
            vo.setCircuitOpenUntil(breaker.openUntil);
            LocalMetrics.Snapshot metric = metrics.snapshot();
            vo.setCacheHits(metric.cacheHits);
            vo.setCircuitRejected(metric.circuitRejected);
            vo.setCacheHitRate(metric.cacheHitRate);
            vo.setP95DurationMs(metric.p95DurationMs);
            vo.setMetricsScope("LOCAL");
            return vo;
        }

        private int value(Integer value, int fallback) {
            return value == null || value <= 0 ? fallback : value;
        }
    }

    private static final class CircuitDecision {

        private final boolean allowed;
        private final long retryAfterSeconds;

        private CircuitDecision(boolean allowed, long retryAfterSeconds) {
            this.allowed = allowed;
            this.retryAfterSeconds = retryAfterSeconds;
        }
    }

    private static final class CircuitSnapshot {

        private final String state;
        private final Date openUntil;

        private CircuitSnapshot(String state, Date openUntil) {
            this.state = state;
            this.openUntil = openUntil;
        }
    }

    private static final class CircuitBreaker {

        private int consecutiveFailures;
        private Date openUntil;
        private boolean halfOpenProbeInFlight;

        synchronized CircuitDecision beforeCall(DataServiceApiPO definition, Date now) {
            if (!Boolean.TRUE.equals(definition.getCircuitBreakerEnabled())) {
                return new CircuitDecision(true, 0L);
            }
            if (openUntil == null) {
                return new CircuitDecision(true, 0L);
            }
            if (now.before(openUntil)) {
                long seconds = Math.max(1L, (openUntil.getTime() - now.getTime()) / 1000L);
                return new CircuitDecision(false, seconds);
            }
            if (halfOpenProbeInFlight) {
                return new CircuitDecision(false, 1L);
            }
            halfOpenProbeInFlight = true;
            return new CircuitDecision(true, 0L);
        }

        synchronized void onSuccess() {
            consecutiveFailures = 0;
            openUntil = null;
            halfOpenProbeInFlight = false;
        }

        synchronized void onFailure(DataServiceApiPO definition, Date now) {
            if (!Boolean.TRUE.equals(definition.getCircuitBreakerEnabled())) {
                return;
            }
            halfOpenProbeInFlight = false;
            consecutiveFailures++;
            int threshold = definition.getCircuitFailureThreshold() == null
                    ? 5 : definition.getCircuitFailureThreshold();
            int recovery = definition.getCircuitRecoverySeconds() == null
                    ? 30 : definition.getCircuitRecoverySeconds();
            if (openUntil != null || consecutiveFailures >= threshold) {
                openUntil = new Date(now.getTime() + recovery * 1000L);
            }
        }

        synchronized void reset() {
            consecutiveFailures = 0;
            openUntil = null;
            halfOpenProbeInFlight = false;
        }

        synchronized CircuitSnapshot snapshot(DataServiceApiPO definition, Date now) {
            if (!Boolean.TRUE.equals(definition.getCircuitBreakerEnabled())) {
                return new CircuitSnapshot("DISABLED", null);
            }
            if (openUntil == null) {
                return new CircuitSnapshot("CLOSED", null);
            }
            if (now.before(openUntil)) {
                return new CircuitSnapshot("OPEN", openUntil);
            }
            return new CircuitSnapshot("HALF_OPEN", openUntil);
        }
    }

    private static final class LocalMetrics {

        private final AtomicLong totalCalls = new AtomicLong();
        private final AtomicLong successCalls = new AtomicLong();
        private final AtomicLong failureCalls = new AtomicLong();
        private final AtomicLong cacheHits = new AtomicLong();
        private final AtomicLong circuitRejected = new AtomicLong();
        private final AtomicLong totalDurationMs = new AtomicLong();
        private final ArrayDeque<Long> durations = new ArrayDeque<>();

        void recordSuccess(long durationMs, boolean cacheHit, Date now) {
            totalCalls.incrementAndGet();
            successCalls.incrementAndGet();
            if (cacheHit) {
                cacheHits.incrementAndGet();
            }
            totalDurationMs.addAndGet(Math.max(0L, durationMs));
            addDuration(durationMs);
        }

        void recordFailure(long durationMs, Date now) {
            totalCalls.incrementAndGet();
            failureCalls.incrementAndGet();
            totalDurationMs.addAndGet(Math.max(0L, durationMs));
            addDuration(durationMs);
        }

        void recordCircuitRejected(Date now) {
            totalCalls.incrementAndGet();
            failureCalls.incrementAndGet();
            circuitRejected.incrementAndGet();
            addDuration(0L);
        }

        private synchronized void addDuration(long durationMs) {
            if (durations.size() >= DEFAULT_P95_SAMPLE_SIZE) {
                durations.removeFirst();
            }
            durations.addLast(Math.max(0L, durationMs));
        }

        synchronized Snapshot snapshot() {
            long total = totalCalls.get();
            long success = successCalls.get();
            long hits = cacheHits.get();
            List<Long> sorted = new ArrayList<>(durations);
            Collections.sort(sorted);
            long p95 = sorted.isEmpty() ? 0L
                    : sorted.get(Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * 0.95D) - 1));
            long average = total == 0L ? 0L : totalDurationMs.get() / total;
            double hitRate = total == 0L ? 0D : (double) hits / total;
            return new Snapshot(total, success, failureCalls.get(), hits, circuitRejected.get(),
                    average, p95, hitRate);
        }

        private static final class Snapshot {

            private final long totalCalls;
            private final long successCalls;
            private final long failureCalls;
            private final long cacheHits;
            private final long circuitRejected;
            private final long averageDurationMs;
            private final long p95DurationMs;
            private final double cacheHitRate;

            private Snapshot(long totalCalls, long successCalls, long failureCalls, long cacheHits,
                             long circuitRejected, long averageDurationMs, long p95DurationMs,
                             double cacheHitRate) {
                this.totalCalls = totalCalls;
                this.successCalls = successCalls;
                this.failureCalls = failureCalls;
                this.cacheHits = cacheHits;
                this.circuitRejected = circuitRejected;
                this.averageDurationMs = averageDurationMs;
                this.p95DurationMs = p95DurationMs;
                this.cacheHitRate = cacheHitRate;
            }
        }
    }
}