package io.yak.ops.plugin.task.api.log;

import io.yak.ops.common.logging.TaskLogContext;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TaskLogContextTest {

    @Test
    void taskScopeRestoresThePreviousContext() {
        MDC.put("requestId", "outer");

        try (TaskLogContext.Scope ignored = TaskLogContext.openTask(35, 41, "/tmp/41.log")) {
            assertEquals("35", MDC.get(TaskLogContext.WORKFLOW_INSTANCE_ID));
            assertEquals("41", MDC.get(TaskLogContext.TASK_INSTANCE_ID));
            assertEquals("/tmp/41.log", MDC.get(TaskLogContext.TASK_INSTANCE_LOG_FULL_PATH));
            assertNull(MDC.get(TaskLogContext.FLINK_JOB_ID));
        }

        assertEquals("outer", MDC.get("requestId"));
        assertNull(MDC.get(TaskLogContext.TASK_INSTANCE_ID));
        MDC.clear();
    }

    @Test
    void taskScopePreservesAnOuterWorkflowIdWhenNoReplacementIsProvided() {
        MDC.put(TaskLogContext.WORKFLOW_INSTANCE_ID, "35");

        try (TaskLogContext.Scope ignored = TaskLogContext.openTask(null, 41, null)) {
            assertEquals("35", MDC.get(TaskLogContext.WORKFLOW_INSTANCE_ID));
            assertEquals("41", MDC.get(TaskLogContext.TASK_INSTANCE_ID));
        } finally {
            MDC.clear();
        }
    }

    @Test
    void wrappedRunnableDoesNotLeakContextIntoAReusedThread() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            MDC.put(TaskLogContext.TASK_INSTANCE_ID, "41");
            Runnable wrapped = TaskLogContext.wrap(() -> {
                assertEquals("41", MDC.get(TaskLogContext.TASK_INSTANCE_ID));
                MDC.put("unexpected", "leaked");
            });
            MDC.clear();

            executor.submit(wrapped).get(5, TimeUnit.SECONDS);
            executor.submit(() -> {
                assertNull(MDC.get(TaskLogContext.TASK_INSTANCE_ID));
                assertNull(MDC.get("unexpected"));
            }).get(5, TimeUnit.SECONDS);
        } finally {
            MDC.clear();
            executor.shutdownNow();
        }
    }
}
