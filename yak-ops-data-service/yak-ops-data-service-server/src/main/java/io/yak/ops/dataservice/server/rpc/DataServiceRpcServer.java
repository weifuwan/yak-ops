package io.yak.ops.dataservice.server.rpc;

import io.yak.ops.extract.base.config.NettyServerConfig;
import io.yak.ops.extract.base.server.SpringServerMethodInvokerDiscovery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DataServiceRpcServer extends SpringServerMethodInvokerDiscovery implements AutoCloseable {

    public DataServiceRpcServer(@Value("${data-service.rpc-port:50062}") int port) {
        super(NettyServerConfig.builder()
                .serverName("DataServiceRpcServer")
                .listenPort(port)
                .build());
    }
}
