package io.yak.ops.plugin.task.datasync.execution;

import lombok.Builder;
import lombok.Value;

/** Immutable snapshot of a completed Flink checkpoint usable for restoring a new execution. */
@Value
@Builder
public class RecoveryPointSnapshot {

    String recoveryPointId;

    String checkpointId;

    String recoveryType;

    String restorePath;

    long completedAt;
}
