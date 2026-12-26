package io.yak.ops.dataservice.server;

import io.yak.ops.common.CommonConfiguration;
import io.yak.ops.common.lifecycle.ServerLifeCycleManager;
import io.yak.ops.common.thread.DefaultUncaughtExceptionHandler;
import io.yak.ops.dao.DaoConfiguration;
import io.yak.ops.dataservice.config.DataServiceCoreConfiguration;
import io.yak.ops.dataservice.server.registry.DataServiceHeartbeatTask;
import io.yak.ops.dataservice.server.rpc.DataServiceRpcServer;
import io.yak.ops.plugin.datasource.api.plugin.DataSourcePluginManager;
import io.yak.ops.registry.api.RegistryConfiguration;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@EnableScheduling
@Import({CommonConfiguration.class,
        DaoConfiguration.class,
        RegistryConfiguration.class,
        DataServiceCoreConfiguration.class})
@SpringBootApplication(scanBasePackages = "io.yak.ops.dataservice.server")
public class DataServiceServer {

    @Autowired
    private DataServiceRpcServer dataServiceRpcServer;

    @Autowired
    private DataServiceHeartbeatTask heartbeatTask;

    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler(DefaultUncaughtExceptionHandler.getInstance());
        SpringApplication.run(DataServiceServer.class, args);
    }

    @PostConstruct
    public void run() {
        ServerLifeCycleManager.toRunning();
        log.info("DataServiceServer is starting ...");
        DataSourcePluginManager.loadDataSourcePlugin();
        dataServiceRpcServer.start();
        heartbeatTask.start();
        log.info("DataServiceServer is started");
    }

    @PreDestroy
    public void close() {
        try {
            if (!ServerLifeCycleManager.toStopped()) {
                return;
            }
            log.info("DataServiceServer is stopping ...");
            heartbeatTask.shutdown();
            dataServiceRpcServer.close();
            log.info("DataServiceServer stopped");
        } catch (Exception exception) {
            log.error("DataServiceServer stop failed", exception);
        }
    }
}
