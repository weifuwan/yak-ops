package io.yak.ops.dataservice.server.rpc;

import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.dataservice.execution.DataServiceInvoker;
import io.yak.ops.dataservice.service.DataServiceRuntimeService;
import io.yak.ops.extract.dataservice.IDataServiceRuntimeOperator;
import io.yak.ops.extract.dataservice.request.DataServiceQueryData;
import io.yak.ops.extract.dataservice.request.DataServiceRuntimeStatusRequest;
import io.yak.ops.extract.dataservice.request.DataServiceRuntimeStatusResponse;
import io.yak.ops.extract.dataservice.request.DataServiceTestRequest;
import io.yak.ops.extract.dataservice.request.DataServiceTestResponse;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataServiceRuntimeOperatorImpl implements IDataServiceRuntimeOperator {

    private final DataServiceRuntimeService runtimeService;
    private final DataServiceInvoker invoker;

    @Override
    public DataServiceRuntimeStatusResponse runtimeStatus(DataServiceRuntimeStatusRequest request) {
        DataServiceRuntimeStatusResponse response = new DataServiceRuntimeStatusResponse();
        try {
            if (request == null || request.getProjectCode() == null || request.getApiId() == null) {
                throw new IllegalArgumentException("Runtime 请求缺少 projectCode 或 apiId");
            }
            DataServiceRuntimeStatusVO status =
                    runtimeService.snapshot(request.getProjectCode(), request.getApiId());
            copy(status, response);
            response.setSuccess(true);
            return response;
        } catch (RuntimeException exception) {
            log.warn("Data Service runtime status failed: {}", exception.getMessage());
            response.setSuccess(false);
            response.setMessage(exception.getMessage());
            return response;
        }
    }

    @Override
    public DataServiceTestResponse test(DataServiceTestRequest request) {
        DataServiceTestResponse response = new DataServiceTestResponse();
        try {
            if (request == null || request.getProjectCode() == null || request.getApiId() == null) {
                throw new IllegalArgumentException("测试请求缺少 projectCode 或 apiId");
            }
            DataServiceQueryResponse result =
                    invoker.test(request.getProjectCode(), request.getApiId(), request.getParameters());
            DataServiceQueryData data = new DataServiceQueryData();
            data.setColumns(result.getColumns());
            data.setColumnTypes(result.getColumnTypes());
            data.setRows(result.getRows());
            data.setTruncated(result.isTruncated());
            data.setRowCount(result.getRowCount());
            data.setDurationMs(result.getDurationMs());
            data.setTotalNum(result.getTotalNum());
            data.setTotalNumCapped(result.isTotalNumCapped());
            data.setPageNum(result.getPageNum());
            data.setPageSize(result.getPageSize());
            data.setRequestId(result.getRequestId());
            response.setData(data);
            response.setSuccess(true);
            return response;
        } catch (RuntimeException exception) {
            log.warn("Data Service test invocation failed: {}", exception.getMessage());
            response.setSuccess(false);
            response.setMessage(exception.getMessage());
            return response;
        }
    }

    private void copy(DataServiceRuntimeStatusVO source, DataServiceRuntimeStatusResponse target) {
        target.setApiId(source.getApiId());
        target.setCacheEnabled(source.getCacheEnabled());
        target.setCacheTtlSeconds(source.getCacheTtlSeconds());
        target.setCacheMaxEntries(source.getCacheMaxEntries());
        target.setCacheEntries(source.getCacheEntries());
        target.setCircuitBreakerEnabled(source.getCircuitBreakerEnabled());
        target.setFailureThreshold(source.getFailureThreshold());
        target.setRecoverySeconds(source.getRecoverySeconds());
        target.setCircuitState(source.getCircuitState());
        target.setCircuitOpenUntil(source.getCircuitOpenUntil());
        target.setTotalCalls(source.getTotalCalls());
        target.setSuccessCalls(source.getSuccessCalls());
        target.setFailureCalls(source.getFailureCalls());
        target.setClientErrorCalls(source.getClientErrorCalls());
        target.setServerFailureCalls(source.getServerFailureCalls());
        target.setCacheHits(source.getCacheHits());
        target.setCircuitRejected(source.getCircuitRejected());
        target.setSuccessRate(source.getSuccessRate());
        target.setCacheHitRate(source.getCacheHitRate());
        target.setAverageDurationMs(source.getAverageDurationMs());
        target.setP95DurationMs(source.getP95DurationMs());
        target.setLastSuccessAt(source.getLastSuccessAt());
        target.setLastFailureAt(source.getLastFailureAt());
        target.setMetricsScope(source.getMetricsScope());
    }
}
