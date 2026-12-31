package io.yak.ops.datasource2.provider.jdbc.operation;

import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Namespace;
import io.yak.ops.meta.api.rel.Column;
import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.rel.TableLayout;
import io.yak.ops.meta.api.rel.Type;
import io.yak.ops.meta.api.rel.TypeConverter;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;

/** 通过等值条件查找对象，名称中的下划线、百分号和点号都按原值处理。 */
public class JdbcTableOperations {

    private static final String LIST_TABLES =
            "SELECT TABLE_SCHEMA, TABLE_NAME FROM information_schema.TABLES "
                    + "WHERE TABLE_SCHEMA = ? ORDER BY TABLE_NAME";
    private static final String LOAD_TABLE =
            "SELECT TABLE_SCHEMA, TABLE_NAME, TABLE_TYPE, ENGINE, TABLE_COMMENT "
                    + "FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
    private static final String LOAD_COLUMNS =
            "SELECT TABLE_SCHEMA, TABLE_NAME, COLUMN_NAME, ORDINAL_POSITION, DATA_TYPE, COLUMN_TYPE, "
                    + "NUMERIC_PRECISION, NUMERIC_SCALE, DATETIME_PRECISION, CHARACTER_MAXIMUM_LENGTH, "
                    + "IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT, COLUMN_KEY "
                    + "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? "
                    + "ORDER BY ORDINAL_POSITION";

    private final TypeConverter converter;

    private final JdbcDialect dialect;

    public JdbcTableOperations(TypeConverter converter, JdbcDialect dialect) {
        this.dialect = dialect;
        this.converter = converter;
    }

    public List<NameIdentifier> listTables(Connection connection, Namespace schema) throws SQLException {
        List<NameIdentifier> tables = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(LIST_TABLES)) {
            statement.setString(1, schema.last());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (schema.last().equals(rows.getString("TABLE_SCHEMA"))) {
                        tables.add(NameIdentifier.of(schema, rows.getString("TABLE_NAME")));
                    }
                }
            }
        }
        return Collections.unmodifiableList(tables);
    }

    public Table loadTable(Connection connection, NameIdentifier table) throws SQLException {
        String tableType;
        String engine;
        String comment;
        try (PreparedStatement statement = connection.prepareStatement(LOAD_TABLE)) {
            bindTable(statement, table);
            try (ResultSet rows = statement.executeQuery()) {
                do {
                    if (!rows.next()) {
                        throw new NoSuchElementException("表不存在或不可见: " + table.getName());
                    }
                } while (!matches(rows, table));
                tableType = rows.getString("TABLE_TYPE");
                engine = rows.getString("ENGINE");
                comment = rows.getString("TABLE_COMMENT");
            }
        }
        List<Column> columns = loadColumns(connection, table);
        if (columns.isEmpty()) {
            throw new NoSuchElementException("表已变更或没有可见字段: " + table.getName());
        }
        TableLayout layout = "BASE TABLE".equalsIgnoreCase(tableType)
                ? dialect.layout(connection, table, engine) : TableLayout.EMPTY;
        return new Table(table, tableType, engine, comment, columns, layout);
    }

    private List<Column> loadColumns(Connection connection, NameIdentifier table) throws SQLException {
        List<Column> columns = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(LOAD_COLUMNS)) {
            bindTable(statement, table);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (matches(rows, table)) {
                        columns.add(readColumn(rows));
                    }
                }
            }
        }
        return columns;
    }

    protected Column readColumn(ResultSet row) throws SQLException {
        Integer precision = nullableInt(row, "NUMERIC_PRECISION");
        if (precision == null) {
            precision = nullableInt(row, "DATETIME_PRECISION");
        }
        long length = row.getLong("CHARACTER_MAXIMUM_LENGTH");
        Long characterLength = row.wasNull() ? null : length;
        Type type = converter.convert(row.getString("DATA_TYPE"), row.getString("COLUMN_TYPE"),
                precision, nullableInt(row, "NUMERIC_SCALE"), characterLength);
        return new Column(row.getString("COLUMN_NAME"), row.getInt("ORDINAL_POSITION"), type,
                "YES".equalsIgnoreCase(row.getString("IS_NULLABLE")), row.getString("COLUMN_DEFAULT"),
                row.getString("COLUMN_COMMENT"), row.getString("COLUMN_KEY"));
    }

    private static Integer nullableInt(ResultSet row, String name) throws SQLException {
        int value = row.getInt(name);
        return row.wasNull() ? null : value;
    }

    private static void bindTable(PreparedStatement statement, NameIdentifier table) throws SQLException {
        statement.setString(1, table.getNamespace().last());
        statement.setString(2, table.getName());
    }

    // 元数据查询可能使用大小写不敏感的排序规则，再按原始标识确认一次。
    private static boolean matches(ResultSet row, NameIdentifier table) throws SQLException {
        return table.getNamespace().last().equals(row.getString("TABLE_SCHEMA"))
                && table.getName().equals(row.getString("TABLE_NAME"));
    }
}
