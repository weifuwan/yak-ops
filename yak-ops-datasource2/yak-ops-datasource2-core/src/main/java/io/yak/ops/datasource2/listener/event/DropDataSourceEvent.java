package io.yak.ops.datasource2.listener.event;

public final class DropDataSourceEvent extends DataSourceEvent {

    public DropDataSourceEvent(long projectCode, long dataSourceId) {
        super(projectCode, dataSourceId);
    }
}
