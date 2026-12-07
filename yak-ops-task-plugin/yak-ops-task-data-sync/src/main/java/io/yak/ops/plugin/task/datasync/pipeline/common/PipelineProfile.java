package io.yak.ops.plugin.task.datasync.pipeline.common;

import io.yak.ops.plugin.task.api.TaskExecutionContext;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** Mode-specific behavior applied around the shared Pipeline compilation flow. */
public interface PipelineProfile {

    default void configure(ObjectNode sink, ObjectNode pipeline) {
        // CDC keeps its configured schema-change behavior.
    }

    default void validateBuildContext(TaskExecutionContext context, ObjectNode source) {
        // Most profiles do not require workflow-level external resources.
    }

    default String sourceDatabase(ObjectNode source) {
        return null;
    }
}
