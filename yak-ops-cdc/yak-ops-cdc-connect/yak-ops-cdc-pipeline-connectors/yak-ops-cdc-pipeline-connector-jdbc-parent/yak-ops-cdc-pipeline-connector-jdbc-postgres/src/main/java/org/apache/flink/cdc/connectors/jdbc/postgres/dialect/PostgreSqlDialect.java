/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.flink.cdc.connectors.jdbc.postgres.dialect;

import org.apache.flink.cdc.common.event.AddColumnEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.JdbcRowConverter;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.cdc.connectors.jdbc.postgres.converter.PostgreSqlRowConverter;
import org.apache.flink.cdc.connectors.jdbc.postgres.type.PostgreSqlTypeTransformer;

import java.util.List;
import java.util.stream.Collectors;

/** PostgreSQL SQL dialect, identifier handling and DDL generation. */
public final class PostgreSqlDialect implements JdbcDialect {

    private final PostgreSqlTypeTransformer typeTransformer = new PostgreSqlTypeTransformer();

    @Override
    public String dialectName() {
        return "postgresql";
    }

    @Override
    public JdbcRowConverter createRowConverter() {
        return new PostgreSqlRowConverter();
    }

    @Override
    public String quoteIdentifier(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    @Override
    public String getUpsertStatement(TableId tableId, Schema schema) {
        List<String> primaryKeys = schema.primaryKeys();
        if (primaryKeys.isEmpty()) {
            throw new IllegalArgumentException(
                    "PostgreSQL JDBC Sink requires a primary key for upsert and delete operations.");
        }

        List<Column> columns = schema.getColumns();
        String columnNames = columns.stream()
                .map(column -> quoteIdentifier(column.getName()))
                .collect(Collectors.joining(", "));
        String placeholders = columns.stream()
                .map(column -> "?")
                .collect(Collectors.joining(", "));
        String conflictColumns = primaryKeys.stream()
                .map(this::quoteIdentifier)
                .collect(Collectors.joining(", "));
        String updates = columns.stream()
                .filter(column -> !primaryKeys.contains(column.getName()))
                .map(column -> quoteIdentifier(column.getName())
                        + " = EXCLUDED." + quoteIdentifier(column.getName()))
                .collect(Collectors.joining(", "));
        String conflictAction = updates.isEmpty() ? "DO NOTHING" : "DO UPDATE SET " + updates;

        return "INSERT INTO " + qualifiedTable(tableId)
                + " (" + columnNames + ") VALUES (" + placeholders + ")"
                + " ON CONFLICT (" + conflictColumns + ") " + conflictAction + ";";
    }

    @Override
    public String getDeleteStatement(TableId tableId, Schema schema) {
        List<String> primaryKeys = schema.primaryKeys();
        if (primaryKeys.isEmpty()) {
            throw new IllegalArgumentException(
                    "PostgreSQL JDBC Sink requires a primary key for upsert and delete operations.");
        }
        String predicates = primaryKeys.stream()
                .map(column -> quoteIdentifier(column) + " = ?")
                .collect(Collectors.joining(" AND "));
        return "DELETE FROM " + qualifiedTable(tableId) + " WHERE " + predicates + ";";
    }

    @Override
    public String buildCreateTableSql(TableId tableId, Schema schema, boolean ignoreIfExists) {
        String columns = schema.getColumns().stream()
                .map(this::buildColumnStatement)
                .collect(Collectors.joining(",\n"));
        StringBuilder sql = new StringBuilder("CREATE TABLE ")
                .append(ignoreIfExists ? "IF NOT EXISTS " : "")
                .append(qualifiedTable(tableId))
                .append(" (\n")
                .append(columns);
        if (!schema.primaryKeys().isEmpty()) {
            String primaryKeys = schema.primaryKeys().stream()
                    .map(this::quoteIdentifier)
                    .collect(Collectors.joining(", "));
            sql.append(",\nPRIMARY KEY (").append(primaryKeys).append(")");
        }
        return sql.append("\n);").toString();
    }

    @Override
    public String buildAlterAddColumnsSql(
            TableId tableId, List<AddColumnEvent.ColumnWithPosition> addedColumns) {
        String columns = addedColumns.stream()
                .map(position -> "ADD COLUMN " + buildColumnStatement(position.getAddColumn()))
                .collect(Collectors.joining(", "));
        return "ALTER TABLE " + qualifiedTable(tableId) + " " + columns + ";";
    }

    @Override
    public String buildRenameColumnSql(TableId tableId, String oldName, String newName) {
        return "ALTER TABLE " + qualifiedTable(tableId)
                + " RENAME COLUMN " + quoteIdentifier(oldName)
                + " TO " + quoteIdentifier(newName) + ";";
    }

    @Override
    public String buildDropColumnSql(TableId tableId, String columnName) {
        return "ALTER TABLE " + qualifiedTable(tableId)
                + " DROP COLUMN " + quoteIdentifier(columnName) + ";";
    }

    @Override
    public String buildAlterColumnTypeSql(TableId tableId, String name, DataType type) {
        String column = quoteIdentifier(name);
        String nullability = type.isNullable()
                ? ", ALTER COLUMN " + column + " DROP NOT NULL"
                : ", ALTER COLUMN " + column + " SET NOT NULL";
        return "ALTER TABLE " + qualifiedTable(tableId)
                + " ALTER COLUMN " + column + " TYPE " + toPostgreSqlType(type)
                + nullability + ";";
    }

    @Override
    public String buildTruncateTableSql(TableId tableId) {
        return "TRUNCATE TABLE " + qualifiedTable(tableId) + ";";
    }

    @Override
    public String buildDropTableSql(TableId tableId, boolean ignoreIfNotExists) {
        return "DROP TABLE " + (ignoreIfNotExists ? "IF EXISTS " : "")
                + qualifiedTable(tableId) + ";";
    }

    public String buildColumnStatement(Column column) {
        StringBuilder sql = new StringBuilder(quoteIdentifier(column.getName()))
                .append(" ")
                .append(columnTypeDefinition(column.getType()));
        String defaultValue = column.getDefaultValueExpression();
        if (defaultValue != null && !defaultValue.trim().isEmpty()) {
            sql.append(" DEFAULT ").append(defaultValue);
        }
        return sql.toString();
    }

    private String columnTypeDefinition(DataType type) {
        return toPostgreSqlType(type) + (type.isNullable() ? "" : " NOT NULL");
    }

    private String toPostgreSqlType(DataType type) {
        return type.accept(typeTransformer);
    }

    private String qualifiedTable(TableId tableId) {
        // The two-part route generated by the current editor is database.table.
        // The database is already selected by the JDBC URL, so PostgreSQL uses public.
        // A three-part route can explicitly carry database.schema.table.
        String schema = tableId.getNamespace() == null ? "public" : tableId.getSchemaName();
        return quoteIdentifier(schema) + "." + quoteIdentifier(tableId.getTableName());
    }
}
