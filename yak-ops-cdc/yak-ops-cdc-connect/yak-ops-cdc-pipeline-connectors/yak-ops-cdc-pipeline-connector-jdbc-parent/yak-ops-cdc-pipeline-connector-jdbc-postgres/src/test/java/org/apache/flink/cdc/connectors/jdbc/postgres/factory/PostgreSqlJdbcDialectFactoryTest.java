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

package org.apache.flink.cdc.connectors.jdbc.postgres.factory;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.catalog.JdbcCatalog;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialectFactory;
import org.apache.flink.cdc.connectors.jdbc.postgres.catalog.PostgreSqlCatalog;
import org.apache.flink.cdc.connectors.jdbc.postgres.converter.PostgreSqlRowConverter;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ServiceLoader;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Verifies PostgreSQL dialect discovery, catalog wiring and timestamp parameter binding. */
class PostgreSqlJdbcDialectFactoryTest {

    private static JdbcSinkConfig config() {
        return new JdbcSinkConfig.Builder()
                .connUrl("jdbc:postgresql://localhost:5432/yak_test")
                .username("yak")
                .password("secret")
                .build();
    }

    @Test
    void serviceLoaderFindsPostgresDialectAndCatalog() {
        JdbcDialectFactory<?> discovered = null;
        for (JdbcDialectFactory<?> candidate : ServiceLoader.load(JdbcDialectFactory.class)) {
            if ("postgresql".equals(candidate.identifier())) {
                discovered = candidate;
                break;
            }
        }
        assertNotNull(discovered, "PostgreSQL JDBC dialect SPI is not registered");

        PostgreSqlJdbcDialectFactory factory = new PostgreSqlJdbcDialectFactory();
        JdbcDialect dialect = factory.createDialect(config());
        JdbcCatalog catalog = factory.createCatalog(config(), dialect);

        assertInstanceOf(PostgreSqlRowConverter.class, dialect.createRowConverter());
        assertInstanceOf(PostgreSqlCatalog.class, catalog);
        catalog.close();
    }

    @Test
    void bindsTimestampWithTimeZoneAsOffsetDateTime() throws Exception {
        Schema schema = Schema.newBuilder()
                .physicalColumn("recorded_at", DataTypes.TIMESTAMP_LTZ(3))
                .build();
        Instant instant = Instant.parse("2026-12-15T08:30:00Z");
        JdbcRowData row = new JdbcRowData(
                RowKind.INSERT, TableId.tableId("target_db", "events"), schema, new Object[] {instant});
        AtomicReference<Object> bound = new AtomicReference<>();
        PreparedStatement statement = (PreparedStatement) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {PreparedStatement.class},
                (proxy, method, args) -> {
                    if ("setObject".equals(method.getName())) {
                        bound.set(args[1]);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });

        new PostgreSqlRowConverter()
                .createStatementBuilder(schema, schema.getColumnNames(), schema.getColumnNames())
                .accept(statement, row);

        assertInstanceOf(OffsetDateTime.class, bound.get());
        assertEquals(instant, ((OffsetDateTime) bound.get()).toInstant());
    }

    @Test
    void bindsNullTimestampWithTimeZoneUsingJdbcType() throws Exception {
        Schema schema = Schema.newBuilder()
                .physicalColumn("recorded_at", DataTypes.TIMESTAMP_LTZ(3))
                .build();
        JdbcRowData row = new JdbcRowData(
                RowKind.INSERT, TableId.tableId("target_db", "events"), schema, new Object[] {null});
        AtomicReference<Integer> jdbcType = new AtomicReference<>();
        PreparedStatement statement = (PreparedStatement) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {PreparedStatement.class},
                (proxy, method, args) -> {
                    if ("setNull".equals(method.getName())) {
                        jdbcType.set((Integer) args[1]);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });

        new PostgreSqlRowConverter()
                .createStatementBuilder(schema, schema.getColumnNames(), schema.getColumnNames())
                .accept(statement, row);

        assertEquals(Types.TIMESTAMP_WITH_TIMEZONE, jdbcType.get());
    }
}
