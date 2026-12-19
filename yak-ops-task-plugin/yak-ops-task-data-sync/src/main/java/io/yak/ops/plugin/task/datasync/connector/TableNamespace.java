package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.TableRef;

import com.fasterxml.jackson.databind.JsonNode;

/** Database and optional schema selected for a data source. */
public final class TableNamespace {
    private final String database;
    private final String schema;

    public TableNamespace(String database, String schema) {
        this.database = database;
        this.schema = schema;
    }

    public String database() { return database; }
    public String schema() { return schema; }

    public static TableNamespace resolve(DataSourceParameters resource, boolean schemaRequired) {
        JsonNode connection = JSONUtils.parseObject(resource.getConnectionParams(), JsonNode.class);
        if (connection == null || !connection.path("database").isTextual()
                || (schemaRequired && !connection.path("schema").isTextual())) {
            throw new IllegalArgumentException("数据源连接参数无效");
        }
        String database = identifier(connection.path("database").asText(null), "database");
        String schema = null;
        if (schemaRequired) {
            schema = identifier(connection.path("schema").asText(null), "schema");
        }
        return new TableNamespace(database, schema);
    }

    public String path() {
        if (schema == null) {
            return database;
        }
        return database + "." + schema;
    }

    public String qualify(String table) {
        return path() + "." + identifier(table, "table");
    }

    public String resolveTable(TableRef ref) {
        if (ref.database() != null && !database.equals(ref.database())) {
            throw new IllegalArgumentException("来源库已变更，请重新选择表");
        }
        if (ref.schema() != null && !ref.schema().isBlank() && !ref.schema().equals(schema)) {
            throw new IllegalArgumentException("来源 Schema 不匹配");
        }
        return qualify(ref.table());
    }

    private static String identifier(String value, String key) {
        if (value == null || !value.matches("[A-Za-z0-9_$-]+")) {
            throw new IllegalArgumentException("无效的 " + key);
        }
        return value;
    }
}
