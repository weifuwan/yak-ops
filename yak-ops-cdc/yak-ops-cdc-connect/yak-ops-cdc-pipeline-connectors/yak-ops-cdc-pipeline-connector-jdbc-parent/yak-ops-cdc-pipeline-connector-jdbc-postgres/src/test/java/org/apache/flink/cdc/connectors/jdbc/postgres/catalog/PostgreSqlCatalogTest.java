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

package org.apache.flink.cdc.connectors.jdbc.postgres.catalog;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.postgres.dialect.PostgreSqlDialect;

import org.junit.jupiter.api.Test;

import java.sql.Types;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tests PostgreSQL JDBC metadata conversion without requiring a live database. */
class PostgreSqlCatalogTest {

    @Test
    void mapsPostgresSpecificTypesWithoutLosingTemporalSemantics() {
        JdbcSinkConfig config = new JdbcSinkConfig.Builder()
                .connUrl("jdbc:postgresql://localhost:5432/yak_test")
                .username("yak")
                .password("secret")
                .build();
        try (PostgreSqlCatalog catalog = new PostgreSqlCatalog(new PostgreSqlDialect(), config)) {
            assertEquals(DataTypes.STRING(), catalog.fromJdbcColumn(Types.OTHER, "jsonb", 0, 0));
            assertEquals(DataTypes.STRING(), catalog.fromJdbcColumn(Types.OTHER, "uuid", 0, 0));
            assertEquals(DataTypes.DECIMAL(38, 18), catalog.fromJdbcColumn(Types.NUMERIC, "numeric", 0, 0));
            assertEquals(DataTypes.BYTES(), catalog.fromJdbcColumn(Types.BIT, "bit", 8, 0));
            assertEquals(DataTypes.BOOLEAN(), catalog.fromJdbcColumn(Types.BIT, "bit", 1, 0));
            assertEquals(
                    DataTypes.TIMESTAMP_LTZ(6),
                    catalog.fromJdbcColumn(Types.TIMESTAMP_WITH_TIMEZONE, "timestamptz", 29, 6));
            assertEquals(
                    DataTypes.TIMESTAMP(3),
                    catalog.fromJdbcColumn(Types.TIMESTAMP, "timestamp", 23, 3));
            assertEquals(DataTypes.BYTES(), catalog.fromJdbcColumn(Types.BINARY, "bytea", 0, 0));
            assertEquals("public", catalog.jdbcSchema(null, TableId.tableId("target_db", "orders")));
            assertEquals("sales", catalog.jdbcSchema(null, TableId.tableId("target_db", "sales", "orders")));
        }
    }
}
