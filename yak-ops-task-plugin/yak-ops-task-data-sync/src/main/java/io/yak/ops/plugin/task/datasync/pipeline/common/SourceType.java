package io.yak.ops.plugin.task.datasync.pipeline.common;

/** Source connector profile used by offline and realtime pipeline rules. */
public enum SourceType {
    JDBC("jdbc", false),
    MYSQL_CDC("mysql", true),
    POSTGRES_CDC("postgres", true);

    private final String connectorType;
    private final boolean realtime;

    SourceType(String connectorType, boolean realtime) {
        this.connectorType = connectorType;
        this.realtime = realtime;
    }

    public String connectorType() {
        return connectorType;
    }

    public boolean isJdbc() {
        return this == JDBC;
    }

    public boolean isRealtime() {
        return realtime;
    }
}
