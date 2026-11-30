package io.yak.ops.api.service.datasync.lifecycle;

import io.yak.ops.common.enums.TaskExecuteType;

import java.util.List;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Resolves the lifecycle implementation from the persisted task execution type. */
@Component
@RequiredArgsConstructor
public class DataSyncLifecycleStrategyResolver {

    private final List<DataSyncLifecycleStrategy> strategies;

    public DataSyncLifecycleStrategy resolve(TaskExecuteType executeType) {
        return strategies.stream()
                .filter(strategy -> strategy.supports(executeType))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported DATA_SYNC execution type: " + executeType));
    }
}
