package io.yak.ops.plugin.task.api.log;

import io.yak.ops.common.logging.TaskLogRegistry;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.sift.AbstractDiscriminator;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Getter
@Setter
public class TaskLogDiscriminator extends AbstractDiscriminator<ILoggingEvent> {

    private String key;

    private String logBase;

    @Override
    public String getDiscriminatingValue(ILoggingEvent event) {
        String taskLogPath = TaskLogRegistry.resolveTaskLogPath(
                event.getMDCPropertyMap(), Thread.currentThread().getContextClassLoader());
        if (taskLogPath == null) {
            log.error("Task log path could not be resolved for logger={}, thread={}",
                    event.getLoggerName(), event.getThreadName());
        }
        return taskLogPath;
    }
}
