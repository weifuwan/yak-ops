package io.yak.ops.api.dto.datasync;

import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;

import lombok.Data;

@Data
public class DataSyncTaskRequest {

    private String name;
    private String remark;
    private Integer expectedRevision;
    private Integer expectedAlertRevision;
    private SyncDefinition parameters;
    private String warningType;
    private Integer warningGroupId;
}
