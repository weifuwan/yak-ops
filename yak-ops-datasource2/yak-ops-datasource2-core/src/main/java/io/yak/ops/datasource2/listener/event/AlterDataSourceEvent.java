package io.yak.ops.datasource2.listener.event;

public final class AlterDataSourceEvent extends DataSourceEvent {

    public AlterDataSourceEvent(long projectCode, long dataSourceId) {
        super(projectCode, dataSourceId);
    }
}
