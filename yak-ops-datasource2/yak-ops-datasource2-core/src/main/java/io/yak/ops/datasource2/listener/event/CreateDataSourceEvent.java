package io.yak.ops.datasource2.listener.event;

public final class CreateDataSourceEvent extends DataSourceEvent {

    public CreateDataSourceEvent(long projectCode, long dataSourceId) {
        super(projectCode, dataSourceId);
    }
}
