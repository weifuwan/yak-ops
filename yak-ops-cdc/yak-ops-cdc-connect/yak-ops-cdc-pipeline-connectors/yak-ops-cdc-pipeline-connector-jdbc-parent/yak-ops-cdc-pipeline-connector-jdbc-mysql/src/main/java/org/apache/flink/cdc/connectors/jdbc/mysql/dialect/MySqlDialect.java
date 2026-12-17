package org.apache.flink.cdc.connectors.jdbc.mysql.dialect;

import org.apache.flink.cdc.common.event.AddColumnEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.utils.StringUtils;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.JdbcRowConverter;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.cdc.connectors.jdbc.mysql.converter.DefaultValueConverter;
import org.apache.flink.cdc.connectors.jdbc.mysql.converter.DefaultValueResult;
import org.apache.flink.cdc.connectors.jdbc.mysql.converter.MySqlRowConverter;
import org.apache.flink.cdc.connectors.jdbc.mysql.type.MySqlTypeTransformer;

import org.apache.flink.shaded.guava31.com.google.common.collect.ImmutableSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** MySQL SQL dialect and JDBC type mapping. */
public class MySqlDialect implements JdbcDialect {

    private static final Logger LOG = LoggerFactory.getLogger(MySqlDialect.class);
    private static final String RENAME_DDL = "ALTER TABLE %s RENAME COLUMN `%s` TO `%s`;";
    private static final String DROP_COLUMN_DDL = "ALTER TABLE %s DROP COLUMN `%s`;";
    private static final Set<String> COLUMN_TYPES_THAT_DO_NOT_SUPPORT_DEFAULT_VALUE =
            ImmutableSet.of("BLOB", "TEXT", "GEOMETRY", "JSON");

    // Stateless converter shared by dialect instances; keeping it static avoids serializing it
    // as part of the Flink operator's serialized JdbcDialect.
    private static final DefaultValueConverter DEFAULT_VALUE_CONVERTER = new DefaultValueConverter();
    private final String defaultValueFailurePolicy;

    public MySqlDialect() {
        this("FAIL");
    }

    public MySqlDialect(String defaultValueFailurePolicy) {
        this.defaultValueFailurePolicy =
                defaultValueFailurePolicy == null
                        ? "FAIL"
                        : defaultValueFailurePolicy.toUpperCase(java.util.Locale.ROOT);
    }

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
                            .map(key -> "`" + key + "`")
                            .collect(Collectors.joining(", "));
            sql.append(",\nPRIMARY KEY (").append(primaryKeys).append(")");
        }
        return sql.append("\n);").toString();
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
                new StringBuilder("`")
                        .append(column.getName())
                        .append("` ")
                        .append(columnTypeDefinition(column.getType()));

        if (!StringUtils.isNullOrWhitespaceOnly(column.getComment())) {
            sql.append(String.format(" COMMENT '%s'", column.getComment()));
        }
        appendDefaultValue(sql, column);
        return sql.toString();
    }

    private String buildAddColumnStmt(AddColumnEvent.ColumnWithPosition position) {
        Column column = position.getAddColumn();
        StringBuilder sql =
                new StringBuilder("ADD COLUMN `")
                        .append(column.getName())
                        .append("` ")
                        .append(columnTypeDefinition(column.getType()));
        if (column.getComment() != null) {
            sql.append(" COMMENT '").append(column.getComment()).append("'");
        }
        appendDefaultValue(sql, column);
        switch (position.getPosition()) {
            case FIRST:
                sql.append(" FIRST");
                break;
            case AFTER:
                sql.append(" AFTER `").append(position.getExistedColumnName()).append("`");
                break;
            case BEFORE:
                sql.append(" BEFORE `").append(position.getExistedColumnName()).append("`");
                break;
            case LAST:
            default:
                break;
        }
        return sql.toString();
    }

    private void appendDefaultValue(StringBuilder sql, Column column) {
        String source = column.getDefaultValueExpression();
        if (StringUtils.isNullOrWhitespaceOnly(source)) {
            return;
        }

        DefaultValueResult result = DEFAULT_VALUE_CONVERTER.convert(source, column.getType());
        if (result.getStatus() == DefaultValueResult.Status.INVALID) {
            throw new IllegalArgumentException(
                    String.format(
                            "Invalid default value '%s' for MySQL column '%s': %s",
                            source, column.getName(), result.getReason()));
        }
        if (result.getStatus() == DefaultValueResult.Status.UNSUPPORTED) {
            handleUnsupportedDefault(column, source, result.getReason());
            return;
        }

        String mysqlType = toMySqlType(column.getType());
        if (COLUMN_TYPES_THAT_DO_NOT_SUPPORT_DEFAULT_VALUE.contains(mysqlType)
                || mysqlType.contains("TEXT")
                || mysqlType.contains("BLOB")) {
            handleUnsupportedDefault(
                    column,
                    source,
                    "MySQL column type " + mysqlType + " does not support this default definition.");
            return;
        }
        if (result.getExpression() != null) {
            sql.append(" DEFAULT ").append(result.getExpression());
        }
    }

    private void handleUnsupportedDefault(Column column, String source, String reason) {
        String message =
                String.format(
                        "Cannot convert default value '%s' for MySQL column '%s': %s",
                        source, column.getName(), reason);
        if ("OMIT_WITH_WARNING".equals(defaultValueFailurePolicy)) {
            LOG.warn("{}; default value is omitted from generated DDL.", message);
            return;
        }
        throw new IllegalArgumentException(message);
    }

    private static String columnTypeDefinition(DataType type) {
        return toMySqlType(type) + (type.isNullable() ? "" : " NOT NULL");
    }

    private static String toMySqlType(DataType type) {
        return type.accept(new MySqlTypeTransformer());
    }
}
