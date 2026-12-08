package io.yak.ops.plugin.task.api.log;

import io.yak.ops.common.logging.TaskLogContext;
import io.yak.ops.common.logging.TaskLogRegistry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TaskLogRegistryTest {

    @AfterEach
    void clearJobs() {
        TaskLogRegistry.unregisterJob("job-41");
        TaskLogRegistry.unregisterJob("job-42");
    }

    @Test
    void resolvesFlinkJobMdcToTheOwningTaskLog() {
        TaskLogRegistry.registerJob("job-41", "/logs/41.log");
        Map<String, String> eventMdc =
                Collections.singletonMap(TaskLogContext.FLINK_JOB_ID, "job-41");

        assertEquals("/logs/41.log", TaskLogRegistry.resolveTaskLogPath(eventMdc, null));
    }

    @Test
    void refusesAmbiguousClassloaderMappingsAndRecoversAfterRelease() {
        ClassLoader sharedClassLoader = new ClassLoader() {};
        TaskLogRegistry.registerJob("job-41", "/logs/41.log");
        TaskLogRegistry.registerJob("job-42", "/logs/42.log");
        TaskLogRegistry.registerClassLoader(sharedClassLoader, "job-41");
        TaskLogRegistry.registerClassLoader(sharedClassLoader, "job-42");

        assertNull(TaskLogRegistry.resolveTaskLogPath(Collections.emptyMap(), sharedClassLoader));

        TaskLogRegistry.unregisterJob("job-41");
        assertEquals("/logs/42.log",
                TaskLogRegistry.resolveTaskLogPath(Collections.emptyMap(), sharedClassLoader));
    }

    @Test
    void eventJobIdTakesPrecedenceOverTheCurrentClassloader() {
        ClassLoader classLoader = new ClassLoader() {};
        TaskLogRegistry.registerJob("job-41", "/logs/41.log");
        TaskLogRegistry.registerJob("job-42", "/logs/42.log");
        TaskLogRegistry.registerClassLoader(classLoader, "job-42");
        Map<String, String> eventMdc = new HashMap<>();
        eventMdc.put(TaskLogContext.FLINK_JOB_ID, "job-41");

        assertEquals("/logs/41.log", TaskLogRegistry.resolveTaskLogPath(eventMdc, classLoader));
    }
}
