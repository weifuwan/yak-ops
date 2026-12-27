package io.yak.ops.dataservice.server.maintenance;

import io.yak.ops.dataservice.service.DataServiceObservabilityService;
import io.yak.ops.registry.api.RegistryClient;
import io.yak.ops.registry.api.RegistryLock;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataServiceMaintenanceScheduler {

    private static final String MAINTENANCE_LOCK = "/lock/data-service/observability-maintenance";

    private final DataServiceObservabilityService observabilityService;
    private final RegistryClient registryClient;

    @Scheduled(cron = "${data-service.observability.maintenance-cron:0 20 3 * * *}")
    public void maintain() {
        try (RegistryLock ignored = registryClient.getLock(MAINTENANCE_LOCK)) {
            observabilityService.maintain();
        } catch (RuntimeException exception) {
            log.warn("Data Service observability maintenance skipped or failed: {}", exception.getMessage());
        }
    }
}
