package io.yak.ops.datasource2.provider.jdbc.operation;

import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Namespace;
import io.yak.ops.meta.api.Schema;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;

/** 使用 information_schema 读取当前账号可见的库，不切换会话的默认库。 */
public class JdbcDatabaseOperations {

    private static final String LIST_SCHEMAS =
            "SELECT SCHEMA_NAME FROM information_schema.SCHEMATA ORDER BY SCHEMA_NAME";
    private static final String LOAD_SCHEMA =
            "SELECT SCHEMA_NAME, DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME "
                    + "FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = ?";

    public List<NameIdentifier> listSchemas(Connection connection, Namespace catalog) throws SQLException {
        List<NameIdentifier> schemas = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(LIST_SCHEMAS);
                ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                schemas.add(NameIdentifier.of(catalog, rows.getString("SCHEMA_NAME")));
            }
        }
        return Collections.unmodifiableList(schemas);
    }

    public Schema loadSchema(Connection connection, NameIdentifier schema) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(LOAD_SCHEMA)) {
            statement.setString(1, schema.getName());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (schema.getName().equals(rows.getString("SCHEMA_NAME"))) {
                        return new Schema(schema, rows.getString("DEFAULT_CHARACTER_SET_NAME"),
                                rows.getString("DEFAULT_COLLATION_NAME"));
                    }
                }
            }
        }
        throw new NoSuchElementException("数据库不存在或不可见: " + schema.getName());
    }
}
