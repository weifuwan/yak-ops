package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.common.model.Server;
import io.yak.ops.dataservice.api.vo.DataServiceQueryResponse;
import io.yak.ops.dataservice.api.vo.DataServiceRuntimeStatusVO;
import io.yak.ops.extract.base.client.Clients;
import io.yak.ops.extract.base.utils.Host;
import io.yak.ops.extract.dataservice.IDataServiceRuntimeOperator;
import io.yak.ops.extract.dataservice.request.DataServiceQueryData;
import io.yak.ops.extract.dataservice.request.DataServiceRuntimeStatusRequest;
import io.yak.ops.extract.dataservice.request.DataServiceRuntimeStatusResponse;
import io.yak.ops.extract.dataservice.request.DataServiceTestRequest;
import io.yak.ops.extract.dataservice.request.DataServiceTestResponse;
import io.yak.ops.registry.api.RegistryClient;
import io.yak.ops.registry.api.enums.RegistryNodeType;

import org.apache.commons.collections4.CollectionUtils;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class DataServiceRuntimeClient {

    private final RegistryClient registryClient;

    public DataServiceRuntimeStatusVO runtimeStatus(long projectCode, long apiId) {
        DataServiceRuntimeStatusRequest request = new DataServiceRuntimeStatusRequest(projectCode, apiId);
        DataServiceRuntimeStatusResponse response;
        try {
            response = client().runtimeStatus(request);
        } catch (Exception exception) {
            throw new ServiceException(Status.DATA_SERVICE_RUNTIME_ERROR, exception.getMessage());
        }
        if (response == null || !response.isSuccess()) {
            throw new ServiceException(Status.DATA_SERVICE_RUNTIME_ERROR,
                    response == null ? "empty response" : response.getMessage());
        }
        return toStatusVO(response);
    }

    public DataServiceQueryResponse test(long projectCode, long apiId, Map<String, String> parameters) {
        DataServiceTestRequest request = new DataServiceTestRequest(projectCode, apiId, parameters);
        DataServiceTestResponse response;
        try {
            response = client().test(request);
        } catch (Exception exception) {
            throw new ServiceException(Status.DATA_SERVICE_RUNTIME_ERROR, exception.getMessage());
        }
        if (response == null) {
            throw new ServiceException(Status.DATA_SERVICE_RUNTIME_ERROR, "empty response");
        }
        if (!response.isSuccess()) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(),
                    response.getMessage());
        }
        return toQueryResponse(response.getData());
    }

    private IDataServiceRuntimeOperator client() {
        List<Server> servers = registryClient.getServerList(RegistryNodeType.DATA_SERVICE_SERVER);
        if (CollectionUtils.isEmpty(servers)) {
            throw new ServiceException(Status.DATA_SERVICE_SERVER_NOT_EXIST);
        }
        Server server = servers.get(0);
        Host host = new Host(server.getHost(), server.getPort());
        return Clients.withService(IDataServiceRuntimeOperator.class).withHost(host.getAddress());
    }

    private DataServiceRuntimeStatusVO toStatusVO(DataServiceRuntimeStatusResponse source) {
        DataServiceRuntimeStatusVO vo = new DataServiceRuntimeStatusVO();
        vo.setApiId(source.getApiId());
        vo.setCacheEnabled(source.getCacheEnabled());
        vo.setCacheTtlSeconds(source.getCacheTtlSeconds());
        vo.setCacheMaxEntries(source.getCacheMaxEntries());
        vo.setCacheEntries(source.getCacheEntries());
        vo.setCircuitBreakerEnabled(source.getCircuitBreakerEnabled());
        vo.setFailureThreshold(source.getFailureThreshold());
        vo.setRecoverySeconds(source.getRecoverySeconds());
        vo.setCircuitState(source.getCircuitState());
        vo.setCircuitOpenUntil(source.getCircuitOpenUntil());
        vo.setTotalCalls(source.getTotalCalls());
        vo.setSuccessCalls(source.getSuccessCalls());
        vo.setFailureCalls(source.getFailureCalls());
        vo.setClientErrorCalls(source.getClientErrorCalls());
        vo.setServerFailureCalls(source.getServerFailureCalls());
        vo.setCacheHits(source.getCacheHits());
        vo.setCircuitRejected(source.getCircuitRejected());
        vo.setSuccessRate(source.getSuccessRate());
        vo.setCacheHitRate(source.getCacheHitRate());
        vo.setAverageDurationMs(source.getAverageDurationMs());
        vo.setP95DurationMs(source.getP95DurationMs());
        vo.setLastSuccessAt(source.getLastSuccessAt());
        vo.setLastFailureAt(source.getLastFailureAt());
        vo.setMetricsScope(source.getMetricsScope());
        return vo;
    }

    private DataServiceQueryResponse toQueryResponse(DataServiceQueryData source) {
        DataServiceQueryResponse response = new DataServiceQueryResponse();
        if (source == null) {
            return response;
        }
        response.setColumns(source.getColumns());
        response.setColumnTypes(source.getColumnTypes());
        response.setRows(source.getRows());
        response.setTruncated(source.isTruncated());
        response.setRowCount(source.getRowCount());
        response.setDurationMs(source.getDurationMs());
        response.setTotalNum(source.getTotalNum());
        response.setTotalNumCapped(source.isTotalNumCapped());
        response.setPageNum(source.getPageNum());
        response.setPageSize(source.getPageSize());
        response.setRequestId(source.getRequestId());
        return response;
    }
}
