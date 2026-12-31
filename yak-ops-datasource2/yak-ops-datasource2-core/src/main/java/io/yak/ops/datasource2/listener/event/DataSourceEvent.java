package io.yak.ops.datasource2.listener.event;

/** Events contain identifiers only, never connection properties. */
public abstract class DataSourceEvent {

    private final long projectCode;
    private final long dataSourceId;

    protected DataSourceEvent(long projectCode, long dataSourceId) {
        this.projectCode = projectCode;
        this.dataSourceId = dataSourceId;
    }

    public long projectCode() {
        return projectCode;
    }

    public long dataSourceId() {
        return dataSourceId;
    }
}
