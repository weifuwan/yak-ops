package io.yak.ops.plugin.task.api.log;

import io.yak.ops.common.logging.TaskLogRegistry;

import org.slf4j.Marker;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.filter.Filter;
import ch.qos.logback.core.spi.FilterReply;

/** Filters log events into the task-instance file selected by their captured context. */
public class TaskLogFilter extends Filter<ILoggingEvent> {

    @Override
    public FilterReply decide(ILoggingEvent event) {
        String taskLogPath = TaskLogRegistry.resolveTaskLogPath(
                event.getMDCPropertyMap(), Thread.currentThread().getContextClassLoader());
        if (taskLogPath == null || taskLogPath.trim().isEmpty()) {
            return FilterReply.DENY;
        }

        Marker marker = event.getMarker();
        if (marker == null) {
            return FilterReply.ACCEPT;
        }
        if (marker.contains(TaskLogMarkers.includeInTaskLog())) {
            return FilterReply.ACCEPT;
        }
        if (marker.contains(TaskLogMarkers.excludeInTaskLog())) {
            return FilterReply.DENY;
        }
        return FilterReply.ACCEPT;
    }
}
