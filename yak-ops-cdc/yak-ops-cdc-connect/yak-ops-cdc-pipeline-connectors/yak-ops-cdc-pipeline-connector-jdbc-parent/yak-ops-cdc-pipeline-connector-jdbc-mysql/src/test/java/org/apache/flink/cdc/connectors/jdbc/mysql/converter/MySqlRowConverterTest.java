package org.apache.flink.cdc.connectors.jdbc.mysql.converter;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tests MySQL-specific JDBC binding for offset-aware CDC values. */
class MySqlRowConverterTest {

    @Test
    void bindsZonedTimestampAsUtcInstant() throws Exception {
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("created_at", DataTypes.TIMESTAMP_TZ(3))
                        .build();
        OffsetDateTime value =
                OffsetDateTime.of(2026, 12, 17, 10, 30, 0, 123_000_000, ZoneOffset.ofHours(8));
        List<Object> parameters = new ArrayList<>();
        PreparedStatement statement =
                (PreparedStatement)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {PreparedStatement.class},
                                (proxy, method, args) -> {
                                    if ("setTimestamp".equals(method.getName())) {
                                        parameters.add(args[1]);
                                        return null;
                                    }
                                    throw new UnsupportedOperationException(method.getName());
                                });

        new MySqlRowConverter()
                .createStatementBuilder(
                        schema, schema.getColumnNames(), schema.getColumnNames())
                .accept(
                        statement,
                        new JdbcRowData(
                                RowKind.INSERT,
                                TableId.tableId("db", "events"),
                                schema,
                                new Object[] {value}));

        assertEquals(1, parameters.size());
        assertEquals(
                Timestamp.from(value.toInstant()),
                parameters.get(0));
    }
}
