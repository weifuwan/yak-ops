package io.yak.ops.plugin.task.datasync.connector;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.enums.DbType;

import com.fasterxml.jackson.databind.JsonNode;

public final class TableNamespace {

    private TableNamespace() {
    }

    public static String resolve(DataSourceParameters resource) {
        JsonNode connection = JSONUtils.parseObject(resource.getConnectionParams(), JsonNode.class);
        String database = part(connection, "database");
        if (resource.getType() == DbType.POSTGRESQL) {
            return database + "." + part(connection, "schema");
        }
        return database;
    }

    private static String part(JsonNode connection, String key) {
        if (connection == null || !connection.path(key).isTextual()
                || !connection.path(key).asText().matches("[A-Za-z0-9_$-]+")) {
            throw new IllegalArgumentException("请检查数据源的 " + key + " 配置");
        }
        return connection.path(key).asText();
    }
}
