package io.yak.ops.plugin.task.api.log;

import io.yak.ops.common.logging.TaskLogContext;
import io.yak.ops.common.logging.TaskLogRegistry;

import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.spi.FilterReply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TaskLogRoutingTest {

    @AfterEach
    void clearJob() {
        TaskLogRegistry.unregisterJob("job-41");
    }

    @Test
    void routesFromTheLoggingEventsCapturedMdc() {
        TaskLogRegistry.registerJob("job-41", "/logs/41.log");
        LoggingEvent event = new LoggingEvent();
        event.setLoggerName("org.apache.flink.runtime.test");
        event.setThreadName("flink-runtime-worker");
        event.setMDCPropertyMap(
                Collections.singletonMap(TaskLogContext.FLINK_JOB_ID, "job-41"));

        assertEquals(FilterReply.ACCEPT, new TaskLogFilter().decide(event));
        assertEquals("/logs/41.log", new TaskLogDiscriminator().getDiscriminatingValue(event));
    }
}
