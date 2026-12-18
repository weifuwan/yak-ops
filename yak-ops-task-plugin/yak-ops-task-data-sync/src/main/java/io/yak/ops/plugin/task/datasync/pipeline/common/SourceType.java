package io.yak.ops.plugin.task.datasync.pipeline.common;

/** Pipeline semantics shared by connectors with the same table path and snapshot behavior. */
public enum SourceType {
    JDBC,
    CDC,
    CDC_WITH_CHUNK_KEY,
    SCHEMA_CDC;

    public boolean isJdbc() {
        return this == JDBC;
    }

    public boolean isRealtime() {
        return !isJdbc();
    }

    public String schemaPolicy() {
        if (this == SCHEMA_CDC) return "required";
        return isJdbc() ? "optional" : "none";
    }

    public boolean supportsChunkKey() {
        return this == CDC_WITH_CHUNK_KEY;
    }
}
