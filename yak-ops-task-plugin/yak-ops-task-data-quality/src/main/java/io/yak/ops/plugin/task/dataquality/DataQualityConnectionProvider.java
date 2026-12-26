package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.plugin.task.api.TaskExecutionContext;

import java.sql.Connection;

/** Opens the target datasource connection for one quality execution. */
public interface DataQualityConnectionProvider {

    Connection open(DataQualityParameters parameters, TaskExecutionContext context) throws Exception;
}
