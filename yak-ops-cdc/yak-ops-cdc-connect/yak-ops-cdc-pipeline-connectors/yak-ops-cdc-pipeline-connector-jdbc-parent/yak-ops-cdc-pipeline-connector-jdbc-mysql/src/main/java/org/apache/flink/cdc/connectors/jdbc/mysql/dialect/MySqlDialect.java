package org.apache.flink.cdc.connectors.jdbc.mysql.dialect;

import org.apache.flink.cdc.common.event.AddColumnEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.utils.StringUtils;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.JdbcRowConverter;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.cdc.connectors.jdbc.mysql.converter.MySqlRowConverter;
import org.apache.flink.cdc.connectors.jdbc.mysql.type.MySqlTypeTransformer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.stream.Collectors;

/** MySQL SQL dialect and JDBC type mapping. */
public class MySqlDialect implements JdbcDialect {

    private static final Logger LOG = LoggerFactory.getLogger(MySqlDialect.class);
    private static final String RENAME_DDL = "ALTER TABLE %s RENAME COLUMN `%s` TO `%s`;";
    private static final String DROP_COLUMN_DDL = "ALTER TABLE %s DROP COLUMN `%s`;";

    @Override
    public String dialectName() {
        return "mysql";
    }

    @Override
    public JdbcRowConverter createRowConverter() {
        return new MySqlRowConverter();
    }

    @Override
    public String quoteIdentifier(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }

    @Override
    public String getUpsertStatement(TableId tableId, Schema schema) {
        List<Column> columns = schema.getColumns();
        String columnNames = columns.stream().map(Column::getName).collect(Collectors.joining(", "));
        String placeholders = columns.stream().map(column -> "?").collect(Collectors.joining(", "));
        String updates =
                columns.stream()
                        .map(column -> column.getName() + " = VALUES(" + column.getName() + ")")
                        .collect(Collectors.joining(", "));
        return "INSERT INTO "
                + tableId.identifier()
                + " ("
                + columnNames
                + ") VALUES ("
                + placeholders
                + ") ON DUPLICATE KEY UPDATE "
                + updates
                + ";";
    }

    @Override
    public String getDeleteStatement(TableId tableId, Schema schema) {
        List<String> deleteColumns =
                schema.primaryKeys().isEmpty() ? schema.getColumnNames() : schema.primaryKeys();
        String predicates =
                deleteColumns.stream()
                        .map(column -> column + " = ?")
                        .collect(Collectors.joining(" AND "));
        return "DELETE FROM " + tableId.identifier() + " WHERE " + predicates;
    }

    @Override
    public String buildCreateTableSql(TableId tableId, Schema schema, boolean ignoreIfExists) {
        String columns =
                schema.getColumns().stream()
                        .map(this::buildColumnStmt)
                        .collect(Collectors.joining(",\n"));
        StringBuilder sql =
                new StringBuilder("CREATE TABLE ")
                        .append(ignoreIfExists ? "IF NOT EXISTS " : "")
                        .append(tableId.identifier())
                        .append(" (\n")
                        .append(columns);
        if (!schema.primaryKeys().isEmpty()) {
            String primaryKeys =
                    schema.primaryKeys().stream()
                            .map(this::quoteIdentifier)
                            .collect(Collectors.joining(", "));
            sql.append(",\nPRIMARY KEY (").append(primaryKeys).append(")");
        }
        sql.append("\n)");
        appendComment(sql, schema.comment());
        return sql.append(';').toString();
    }

    @Override
    public String buildAlterAddColumnsSql(
            TableId tableId, List<AddColumnEvent.ColumnWithPosition> addedColumns) {
        String columns =
                addedColumns.stream()
                        .map(this::buildAddColumnStmt)
                        .collect(Collectors.joining(", "));
        return "ALTER TABLE " + tableId.identifier() + " " + columns + ";";
    }

    @Override
    public String buildRenameColumnSql(TableId tableId, String oldName, String newName) {
        return String.format(RENAME_DDL, tableId.identifier(), oldName, newName);
    }

    @Override
    public String buildDropColumnSql(TableId tableId, String columnName) {
        return String.format(DROP_COLUMN_DDL, tableId.identifier(), columnName);
    }

    @Override
    public String buildAlterColumnTypeSql(TableId tableId, String name, DataType type) {
        return "ALTER TABLE "
                + tableId.identifier()
                + " MODIFY COLUMN `"
                + name
                + "` "
                + columnTypeDefinition(type)
                + ";";
    }

    @Override
    public String buildTruncateTableSql(TableId tableId) {
        return "TRUNCATE TABLE " + tableId.identifier() + ";";
    }

    @Override
    public String buildDropTableSql(TableId tableId, boolean ignoreIfNotExists) {
        return "DROP TABLE "
                + (ignoreIfNotExists ? "IF EXISTS " : "")
                + tableId.identifier()
                + ";";
    }

    public String buildColumnStmt(Column column) {
        StringBuilder sql =
                new StringBuilder(quoteIdentifier(column.getName()))
                        .append(' ')
                        .append(columnTypeDefinition(column.getType()));
        appendComment(sql, column.getComment());
        return sql.toString();
    }

    private String buildAddColumnStmt(AddColumnEvent.ColumnWithPosition position) {
        Column column = position.getAddColumn();
        if (!StringUtils.isNullOrWhitespaceOnly(column.getDefaultValueExpression())) {
            LOG.warn(
                    "Adding MySQL column {} without its source default. Existing rows may need a backfill.",
                    column.getName());
        }
        StringBuilder sql = new StringBuilder("ADD COLUMN ").append(buildColumnStmt(column));
        switch (position.getPosition()) {
            case FIRST:
                sql.append(" FIRST");
                break;
            case AFTER:
                sql.append(" AFTER ").append(quoteIdentifier(position.getExistedColumnName()));
                break;
            case BEFORE:
                sql.append(" BEFORE ").append(quoteIdentifier(position.getExistedColumnName()));
                break;
            case LAST:
            default:
                break;
        }
        return sql.toString();
    }

    private static void appendComment(StringBuilder sql, String comment) {
        if (!StringUtils.isNullOrWhitespaceOnly(comment)) {
            sql.append(" COMMENT '")
                    .append(comment.replace("\\", "\\\\").replace("'", "''"))
                    .append('\'');
        }
    }

    private static String columnTypeDefinition(DataType type) {
        return toMySqlType(type) + (type.isNullable() ? "" : " NOT NULL");
    }

    private static String toMySqlType(DataType type) {
        return type.accept(new MySqlTypeTransformer());
    }
}
