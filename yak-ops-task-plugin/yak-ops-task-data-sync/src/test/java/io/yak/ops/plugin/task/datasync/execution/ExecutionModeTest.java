package io.yak.ops.plugin.task.datasync.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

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
}
