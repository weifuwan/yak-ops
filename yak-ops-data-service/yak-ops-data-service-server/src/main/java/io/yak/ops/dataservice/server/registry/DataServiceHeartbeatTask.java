package io.yak.ops.dataservice.server.registry;

import io.yak.ops.common.enums.ServerStatus;
import io.yak.ops.common.model.BaseHeartBeatTask;
import io.yak.ops.common.model.DataServiceServerHeartBeat;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.common.utils.NetUtils;
import io.yak.ops.common.utils.OSUtils;
import io.yak.ops.meter.metrics.MetricsProvider;
import io.yak.ops.meter.metrics.SystemMetrics;
import io.yak.ops.registry.api.RegistryClient;
import io.yak.ops.registry.api.enums.RegistryNodeType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DataServiceHeartbeatTask extends BaseHeartBeatTask<DataServiceServerHeartBeat> {

    private static final long HEARTBEAT_INTERVAL_MILLIS = 30_000L;

    private final RegistryClient registryClient;
    private final MetricsProvider metricsProvider;
    private final int rpcPort;
    private final int processId;
    private final long startupTime;
    private final String heartBeatPath;

    public DataServiceHeartbeatTask(
            RegistryClient registryClient,
            MetricsProvider metricsProvider,
            @Value("${data-service.rpc-port:50062}") int rpcPort) {
        super("DataServiceHeartbeatTask", HEARTBEAT_INTERVAL_MILLIS);
        this.registryClient = registryClient;
        this.metricsProvider = metricsProvider;
        this.rpcPort = rpcPort;
        this.startupTime = System.currentTimeMillis();
        this.processId = OSUtils.getProcessID();
        this.heartBeatPath = RegistryNodeType.DATA_SERVICE_SERVER.getRegistryPath()
                + "/" + NetUtils.getAddr(rpcPort);
    }

    @Override
    public DataServiceServerHeartBeat getHeartBeat() {
        SystemMetrics metrics = metricsProvider.getSystemMetrics();
        return DataServiceServerHeartBeat.builder()
                .processId(processId)
                .startupTime(startupTime)
                .reportTime(System.currentTimeMillis())
                .jvmCpuUsage(metrics.getJvmCpuUsagePercentage())
                .cpuUsage(metrics.getSystemCpuUsagePercentage())
                .memoryUsage(metrics.getSystemMemoryUsedPercentage())
                .jvmMemoryUsage(metrics.getJvmMemoryUsedPercentage())
                .diskUsage(metrics.getDiskUsedPercentage())
                .serverStatus(ServerStatus.NORMAL)
                .host(NetUtils.getHost())
                .port(rpcPort)
                .rpcPort(rpcPort)
                .build();
    }

    @Override
    public void writeHeartBeat(DataServiceServerHeartBeat heartBeat) {
        registryClient.persistEphemeral(heartBeatPath, JSONUtils.toJsonString(heartBeat));
    }
}
