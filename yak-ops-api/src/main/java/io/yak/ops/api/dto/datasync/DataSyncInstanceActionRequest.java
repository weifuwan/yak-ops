package io.yak.ops.api.dto.datasync;

import io.yak.ops.api.enums.DataSyncInstanceAction;

import lombok.Data;

@Data
public class DataSyncInstanceActionRequest {

    private DataSyncInstanceAction action;

    /**
     * Whether a realtime STOP should create a Savepoint before cancellation.
     * Null keeps the legacy behavior and defaults to true at the controller boundary.
     */
    private Boolean savepoint;
}
