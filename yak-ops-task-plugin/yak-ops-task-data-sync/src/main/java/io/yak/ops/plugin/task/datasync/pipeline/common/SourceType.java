package io.yak.ops.plugin.task.datasync.pipeline.common;

/** Source connector profile used by offline and realtime pipeline rules. */
public enum SourceType {
    JDBC("jdbc", false),
    MYSQL_CDC("mysql", true),
    OCEANBASE_CDC("oceanbase", true),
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

    public static SourceType fromConnectorType(String connectorType) {
        if (connectorType != null) {
            for (SourceType type : values()) {
                if (type.connectorType.equalsIgnoreCase(connectorType.trim())) {
                    return type;
                }
            }
        }
        throw new IllegalArgumentException("Unsupported DATA_SYNC source type: " + connectorType);
    }
}
