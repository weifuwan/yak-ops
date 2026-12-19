package io.yak.ops.plugin.task.datasync.pipeline;

import org.apache.flink.cdc.common.pipeline.PipelineOptions;

import java.util.List;
import java.util.Map;

/** Yak Ops execution policy shared by compilation and the editor's capability response. */
public final class SyncDefaults {
    public static final int PARALLELISM = PipelineOptions.PIPELINE_PARALLELISM.defaultValue();
    public static final int MAX_PARALLELISM = 128;
    public static final int RETAINED_CHECKPOINTS = 3;
    public static final int RESTART_ATTEMPTS = 3;
    public static final int MAX_RESTART_ATTEMPTS = 100;
    public static final String RESTART_DELAY = "10s";
    public static final String CHECKPOINT_INTERVAL = "30s";
    public static final String SCHEMA_BEHAVIOR = "evolve";
    public static final List<String> EXCLUDED_EVENTS = List.of("drop.column", "truncate.table", "drop.table");

    private SyncDefaults() {
    }

    public static Map<String, Object> editor() {
        return Map.of("parallelism", PARALLELISM, "maxParallelism", MAX_PARALLELISM,
                "retainedCheckpoints", RETAINED_CHECKPOINTS, "checkpointInterval", CHECKPOINT_INTERVAL,
                "restartAttempts", RESTART_ATTEMPTS, "maxRestartAttempts", MAX_RESTART_ATTEMPTS,
                "restartDelay", RESTART_DELAY, "schemaBehavior", SCHEMA_BEHAVIOR, "excludedEvents", EXCLUDED_EVENTS);
    }
}
