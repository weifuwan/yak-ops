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
import org.apache.flink.cdc.common.types.DataTypes;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for PostgreSQL DML and DDL generation. */
class PostgreSqlDialectTest {

    private static final PostgreSqlDialect DIALECT = new PostgreSqlDialect();
    private static final TableId TABLE = TableId.tableId("target_db", "orders");

    @Test
    void buildsPostgresCreateTableDdlWithQuotedIdentifiersAndPrimaryKey() {
        Schema schema = Schema.newBuilder()
                .physicalColumn("id", DataTypes.BIGINT().notNull())
                .physicalColumn("customer_name", DataTypes.VARCHAR(120))
                .physicalColumn("amount", DataTypes.DECIMAL(14, 2))
                .physicalColumn("created_at", DataTypes.TIMESTAMP_LTZ(3))
                .physicalColumn("payload", DataTypes.STRING())
                .primaryKey("id")
                .build();

        String ddl = DIALECT.buildCreateTableSql(TABLE, schema, true);

        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS \"public\".\"orders\""), ddl);
        assertTrue(ddl.contains("\"id\" BIGINT NOT NULL"), ddl);
        assertTrue(ddl.contains("\"customer_name\" VARCHAR(120)"), ddl);
        assertTrue(ddl.contains("\"amount\" NUMERIC(14,2)"), ddl);
        assertTrue(ddl.contains("\"created_at\" TIMESTAMP(3) WITH TIME ZONE"), ddl);
        assertTrue(ddl.contains("\"payload\" TEXT"), ddl);
        assertTrue(DIALECT.buildColumnStatement(
                Column.physicalColumn("flags", DataTypes.BINARY(8))).contains("\"flags\" BYTEA"));
        assertTrue(DIALECT.buildColumnStatement(
                Column.physicalColumn("payload_bytes", DataTypes.BYTES())).contains("\"payload_bytes\" BYTEA"));
        assertTrue(ddl.contains("PRIMARY KEY (\"id\")"), ddl);
        assertFalse(ddl.contains("target_db"), ddl);
        assertTrue(
                DIALECT.buildColumnStatement(
                                Column.physicalColumn("zoned_at", DataTypes.TIMESTAMP_TZ(3)))
                        .contains("\\\"zoned_at\\\" TIMESTAMP(3) WITH TIME ZONE"));
    }

    @Test
    void buildsUpsertAndDeleteStatementsUsingPostgresConflictSyntax() {
        Schema schema = Schema.newBuilder()
                .physicalColumn("id", DataTypes.BIGINT().notNull())
                .physicalColumn("display_name", DataTypes.VARCHAR(80))
                .primaryKey("id")
                .build();

        assertEquals(
                "INSERT INTO \"public\".\"orders\" (\"id\", \"display_name\") VALUES (?, ?) "
                        + "ON CONFLICT (\"id\") DO UPDATE SET \"display_name\" = EXCLUDED.\"display_name\";",
                DIALECT.getUpsertStatement(TABLE, schema));
        assertEquals(
                "DELETE FROM \"public\".\"orders\" WHERE \"id\" = ?;",
                DIALECT.getDeleteStatement(TABLE, schema));
    }

    @Test
    void requiresPrimaryKeysForPostgresUpsertAndDelete() {
        Schema schema = Schema.newBuilder()
                .physicalColumn("display_name", DataTypes.VARCHAR(80))
                .build();

        assertThrows(IllegalArgumentException.class, () -> DIALECT.getUpsertStatement(TABLE, schema));
        assertThrows(IllegalArgumentException.class, () -> DIALECT.getDeleteStatement(TABLE, schema));
    }

    @Test
    void generatesPostgresSchemaChangeStatements() {
        String add = DIALECT.buildAlterAddColumnsSql(
                TABLE,
                List.of(
                        AddColumnEvent.last(Column.physicalColumn("status", DataTypes.VARCHAR(32))),
                        AddColumnEvent.last(Column.physicalColumn("active", DataTypes.BOOLEAN().notNull()))));

        assertTrue(add.contains("ALTER TABLE \"public\".\"orders\" ADD COLUMN \"status\" VARCHAR(32)"), add);
        assertTrue(add.contains("ADD COLUMN \"active\" BOOLEAN NOT NULL"), add);
        assertEquals(
                "ALTER TABLE \"public\".\"orders\" RENAME COLUMN \"old_name\" TO \"new_name\";",
                DIALECT.buildRenameColumnSql(TABLE, "old_name", "new_name"));
        assertEquals(
                "ALTER TABLE \"public\".\"orders\" DROP COLUMN \"obsolete\";",
                DIALECT.buildDropColumnSql(TABLE, "obsolete"));
        assertEquals(
                "ALTER TABLE \"public\".\"orders\" ALTER COLUMN \"amount\" TYPE NUMERIC(12,2), "
                        + "ALTER COLUMN \"amount\" DROP NOT NULL;",
                DIALECT.buildAlterColumnTypeSql(TABLE, "amount", DataTypes.DECIMAL(12, 2)));
        assertEquals("TRUNCATE TABLE \"public\".\"orders\";", DIALECT.buildTruncateTableSql(TABLE));
        assertEquals("DROP TABLE IF EXISTS \"public\".\"orders\";", DIALECT.buildDropTableSql(TABLE, true));
    }

    @Test
    void usesExplicitSchemaForThreePartTableIdsAndEscapesIdentifiers() {
        TableId table = TableId.tableId("target_db", "sales", "Order\"Detail");

        assertEquals("\"Order\"\"Detail\"", DIALECT.quoteIdentifier("Order\"Detail"));
        assertTrue(DIALECT.getDeleteStatement(
                table,
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT())
                        .primaryKey("id")
                        .build()).contains("\"sales\".\"Order\"\"Detail\""));
    }
}
