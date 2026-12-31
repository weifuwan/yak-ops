package io.yak.ops.datasource2.provider.jdbc.operation;

import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.rel.ColumnDefinition;
import io.yak.ops.meta.api.rel.Index;
import io.yak.ops.meta.api.rel.TableChange;
import io.yak.ops.meta.api.rel.TableDefinition;
import io.yak.ops.meta.api.rel.TableLayout;
import io.yak.ops.meta.api.rel.Type;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** MySQL 协议方言共用的标识符、索引与结构化 DDL。 */
public abstract class JdbcDialect {

    private final Set<Capability> capabilities;

    protected JdbcDialect(Capability... extra) {
        EnumSet<Capability> supported = EnumSet.of(Capability.SCHEMAS, Capability.TABLES,
                Capability.INDEXES, Capability.PARTITIONS, Capability.CREATE_SCHEMA, Capability.DROP_SCHEMA,
                Capability.CREATE_TABLE, Capability.ADD_COLUMN, Capability.DROP_COLUMN, Capability.RENAME_TABLE,
                Capability.DROP_TABLE);
        Collections.addAll(supported, extra);
        this.capabilities = Collections.unmodifiableSet(supported);
    }

    public final Set<Capability> capabilities() {
        return capabilities;
    }

    protected static String quote(String name) {
        if (name == null || name.trim().isEmpty() || name.indexOf(0) >= 0) {
            throw new IllegalArgumentException("数据库对象名非法");
        }
        return "`" + name.replace("`", "``") + "`";
    }

    protected static String tableName(NameIdentifier table) {
        return quote(table.getNamespace().last()) + "." + quote(table.getName());
    }

    protected List<Index> indexes(Connection connection, NameIdentifier table) throws SQLException {
        List<Index> result = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SHOW INDEX FROM " + tableName(table))) {
            while (rows.next()) {
                result.add(new Index(rows.getString("Key_name"), rows.getString("Index_type"),
                        rows.getInt("Non_unique") == 0, rows.getInt("Seq_in_index"), rows.getString("Column_name")));
            }
        }
        return result;
    }

    public abstract TableLayout layout(Connection connection, NameIdentifier table, String engine) throws SQLException;

    protected abstract String createSuffix(TableDefinition definition, String keys);

    protected abstract String renameTarget(NameIdentifier table, String name);

    protected String columnType(ColumnDefinition column) {
        Type.Kind kind = column.getKind();
        Integer size = column.getSize();
        Integer scale = column.getScale();
        switch (kind) {
            case BOOLEAN:
            case TINYINT:
            case SMALLINT:
            case INT:
            case BIGINT:
            case FLOAT:
            case DOUBLE:
            case DATE:
            case DATETIME:
                return kind.name();
            case CHAR:
            case VARCHAR:
                if (size != null && size > 0 && size <= 65535) {
                    return kind.name() + "(" + size + ")";
                }
                break;
            case DECIMAL:
                if (size != null && scale != null && size > 0 && size <= 38 && scale >= 0 && scale <= size) {
                    return "DECIMAL(" + size + "," + scale + ")";
                }
                break;
            default:
                throw new UnsupportedOperationException("当前方言不支持建表类型 " + kind);
        }
        throw new IllegalArgumentException("字段长度、精度或标度非法");
    }

    private String columnSql(ColumnDefinition column) {
        String sql = quote(column.getName()) + " " + columnType(column) + (column.isNullable() ? " NULL" : " NOT NULL");
        String value = column.getStringDefault();
        if (value != null) {
            if (column.getNumericDefault() != null || value.indexOf('\\') >= 0 || value.indexOf(0) >= 0) {
                throw new IllegalArgumentException("默认值冲突或包含不支持的字符");
            }
            return sql + " DEFAULT '" + value.replace("'", "''") + "'";
        }
        if (column.getNumericDefault() != null) {
            return sql + " DEFAULT " + column.getNumericDefault().toString();
        }
        return sql;
    }

    private String createSql(NameIdentifier table, TableDefinition definition) {
        if (definition.getColumns().isEmpty()) {
            throw new IllegalArgumentException("建表至少需要一个字段");
        }
        Set<String> names = new HashSet<>();
        Set<String> keys = new HashSet<>(definition.getKeyColumns());
        List<String> parts = new ArrayList<>();
        for (ColumnDefinition column : definition.getColumns()) {
            parts.add(columnSql(column));
            if (!names.add(column.getName().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("字段名重复");
            }
            if (keys.remove(column.getName()) && column.isNullable()
                    && definition.getKeyModel() == TableDefinition.KeyModel.PRIMARY) {
                throw new IllegalArgumentException("主键不允许为空");
            }
        }
        if (!keys.isEmpty() || new HashSet<>(definition.getKeyColumns()).size() != definition.getKeyColumns().size()) {
            throw new IllegalArgumentException("键字段重复或不存在");
        }
        String keyList = definition.getKeyColumns().stream().map(JdbcDialect::quote).collect(Collectors.joining(", "));
        return "CREATE TABLE " + tableName(table) + " (" + String.join(", ", parts) + createSuffix(definition, keyList);
    }

    public final void createSchema(Connection connection, NameIdentifier schema) throws SQLException {
        execute(connection, Capability.CREATE_SCHEMA, "CREATE DATABASE " + quote(schema.getName()));
    }

    public final void dropSchema(Connection connection, NameIdentifier schema) throws SQLException {
        execute(connection, Capability.DROP_SCHEMA, "DROP DATABASE " + quote(schema.getName()));
    }

    public final void createTable(Connection connection, NameIdentifier table, TableDefinition definition)
            throws SQLException {
        execute(connection, Capability.CREATE_TABLE, createSql(table, definition));
    }

    public final void dropTable(Connection connection, NameIdentifier table) throws SQLException {
        execute(connection, Capability.DROP_TABLE, "DROP TABLE " + tableName(table));
    }

    public final void alterTable(Connection connection, NameIdentifier table, TableChange change) throws SQLException {
        String prefix = "ALTER TABLE " + tableName(table);
        switch (change.getAction()) {
            case ADD_COLUMN:
                execute(connection, Capability.ADD_COLUMN, prefix + " ADD COLUMN " + columnSql(change.getColumn()));
                break;
            case DROP_COLUMN:
                execute(connection, Capability.DROP_COLUMN, prefix + " DROP COLUMN " + quote(change.getName()));
                break;
            case RENAME_TABLE:
                execute(connection, Capability.RENAME_TABLE, prefix + renameTarget(table, change.getName()));
                break;
            default:
                throw new UnsupportedOperationException("不支持此变更");
        }
    }

    private void execute(Connection connection, Capability capability, String sql) throws SQLException {
        if (!capabilities.contains(capability)) {
            throw new UnsupportedOperationException(capability.name());
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
