package io.yak.ops.plugin.task.datasync.connector.sink;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.spi.enums.DbType;

import java.util.Map;

public interface SinkProvider {

    DbType getDbType();

    String getConnectorType();

    Map<String, String> connectionOptions(DataSourceParameters sink);
}
