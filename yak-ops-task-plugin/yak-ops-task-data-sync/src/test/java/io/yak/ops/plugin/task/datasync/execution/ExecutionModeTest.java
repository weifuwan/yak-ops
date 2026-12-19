package io.yak.ops.plugin.task.datasync.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.common.enums.TaskExecuteType;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Strategy;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

class ExecutionModeTest {

    @Test
    void defaultsMissingRuntimeModeToStreaming() {
        assertEquals(ExecutionMode.STREAMING, ExecutionMode.fromRuntimeMode(null));
        assertEquals(ExecutionMode.STREAMING, ExecutionMode.fromRuntimeMode(""));
        assertEquals(ExecutionMode.STREAMING, ExecutionMode.fromRuntimeMode("  "));
    }

    @Test
    void parsesSupportedRuntimeModesWithoutCaseSensitivity() {
        assertEquals(ExecutionMode.STREAMING, ExecutionMode.fromRuntimeMode(" streaming "));
        assertEquals(ExecutionMode.BATCH, ExecutionMode.fromRuntimeMode("batch"));
    }

    @Test
    void rejectsUnsupportedRuntimeModes() {
        assertThrows(IllegalArgumentException.class, () -> ExecutionMode.fromRuntimeMode("AUTOMATIC"));
    }

    @Test
    void combinesExecutionAndSchedulingTypesWithoutConfusingCdcWithStreaming() {
        assertEquals(TaskExecuteType.BATCH, ExecutionMode.forStrategy(Strategy.FULL).taskType());
        assertEquals(TaskExecuteType.STREAM, ExecutionMode.forStrategy(Strategy.FULL_INCREMENTAL).taskType());
        assertEquals(TaskExecuteType.STREAM, ExecutionMode.forStrategy(Strategy.INCREMENTAL).taskType());
        assertEquals(ExecutionMode.BATCH, ExecutionMode.forStrategy(ExecutionMode.strategy("snapshot")));
    }

    @Test
    void validatesExplicitSettingsAndDefaultsOnlyMissingKeys() {
        ObjectNode pipeline = JsonNodeFactory.instance.objectNode();
        assertEquals(ExecutionMode.STREAMING, ExecutionMode.fromPipeline(pipeline));
        pipeline.put("execution.runtime-mode", " batch ");
        assertEquals(ExecutionMode.BATCH, ExecutionMode.fromPipeline(pipeline));
        pipeline.put("execution.runtime-mode", " ");
        assertThrows(IllegalArgumentException.class, () -> ExecutionMode.fromPipeline(pipeline));
        pipeline.putNull("execution.runtime-mode");
        assertThrows(IllegalArgumentException.class, () -> ExecutionMode.fromPipeline(pipeline));
        pipeline.put("execution.runtime-mode", "INVALID");
        assertThrows(IllegalArgumentException.class, () -> ExecutionMode.fromPipeline(pipeline));
    }
}
