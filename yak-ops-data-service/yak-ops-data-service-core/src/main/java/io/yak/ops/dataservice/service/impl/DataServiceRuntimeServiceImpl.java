package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dataservice.api.dto.DataServiceRuntimePolicyRequest;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.runtime.DataServiceRuntimeMetricsReader;
import io.yak.ops.dataservice.runtime.LocalDataServiceRuntime;
import io.yak.ops.dataservice.service.DataServiceRuntimeService;

import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceRuntimeServiceImpl extends BaseServiceImpl implements DataServiceRuntimeService {

    private final DataServiceApiDao apiDao;
    private final LocalDataServiceRuntime runtime;
    private final DataServiceRuntimeMetricsReader metricsReader;

    @Override
    public DataServiceRuntimeStatusVO snapshot(long projectCode, long apiId) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        DataServiceRuntimeStatusVO local = runtime.snapshot(apiId, api);
        DataServiceRuntimeMetricsReader.ClusterMetrics metrics = metricsReader.load(projectCode, apiId);
        local.setTotalCalls(metrics.getTotalCalls());
        local.setSuccessCalls(metrics.getSuccessCalls());
        local.setFailureCalls(metrics.getFailureCalls());
        local.setClientErrorCalls(metrics.getClientErrorCalls());
        local.setServerFailureCalls(metrics.getServerFailureCalls());
        local.setSuccessRate(metrics.getSuccessRate());
        local.setAverageDurationMs(metrics.getAverageDurationMs());
        local.setP95DurationMs(metrics.getP95DurationMs());
        local.setLastSuccessAt(metrics.getLastSuccessAt());
        local.setLastFailureAt(metrics.getLastFailureAt());
        local.setMetricsScope("CLUSTER_INVOCATION_LOCAL_RESILIENCE");
        return local;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceRuntimeStatusVO updatePolicy(long projectCode, long apiId,
                                                   DataServiceRuntimePolicyRequest request) {
        DataServiceApiPO api = requireApi(projectCode, apiId);
        if (request == null) {
            throw new IllegalArgumentException("Runtime 配置不能为空");
        }
        api.setCacheEnabled(Boolean.TRUE.equals(request.getCacheEnabled()));
        api.setCacheTtlSeconds(range(request.getCacheTtlSeconds(), 60, 1, 3600, "缓存 TTL"));
        api.setCacheMaxEntries(range(request.getCacheMaxEntries(), 200, 1, 5000, "缓存最大条目数"));
        api.setCircuitBreakerEnabled(Boolean.TRUE.equals(request.getCircuitBreakerEnabled()));
        api.setCircuitFailureThreshold(range(request.getFailureThreshold(), 5, 1, 20, "熔断失败阈值"));
        api.setCircuitRecoverySeconds(range(request.getRecoverySeconds(), 30, 1, 300, "熔断恢复时间"));
        api.setRuntimeGeneration(nextGeneration(api.getRuntimeGeneration()));
        api.setUpdateTime(new Date());
        apiDao.updateById(api);
        runtime.invalidate(apiId);
        return snapshot(projectCode, apiId);
    }

    private DataServiceApiPO requireApi(long projectCode, long apiId) {
        DataServiceApiPO api = apiDao.queryByIdAndProject(apiId, projectCode);
        if (api == null) {
            throw new DataServiceNotFoundException("数据服务不存在：" + apiId);
        }
        return api;
    }

    private int range(Integer value, int fallback, int min, int max, String name) {
        int normalized = value == null ? fallback : value;
        if (normalized < min || normalized > max) {
            throw new IllegalArgumentException(name + " 必须在 " + min + "~" + max + " 之间");
        }
        return normalized;
    }

    private long nextGeneration(Long current) {
        long value = current == null || current <= 0L ? 1L : current;
        return value == Long.MAX_VALUE ? 1L : value + 1L;
    }
}
