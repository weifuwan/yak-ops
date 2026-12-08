package org.apache.flink.cdc.connectors.jdbc.split;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.source.dialect.mysql.MySqlJdbcSourceDialect;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcSplitPlannerTest {

    @Test
    void createsAdjacentRangesCoveringTheNumericKeyDomain() {
        TableId tableId = TableId.tableId("orders_db", "orders");
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT())
                        .primaryKey(Collections.singletonList("id"))
                        .build();

        List<JdbcSourceSplit> splits =
                JdbcSplitPlanner.createRangeSplits(
                        tableId,
                        schema,
                        "id",
                        BigDecimal.ONE,
                        BigDecimal.valueOf(100),
                        100,
                        10,
                        2);

        assertEquals(8, splits.size());
        assertEquals(BigDecimal.ONE, splits.get(0).getLowerBound());
        assertEquals(BigDecimal.valueOf(100), splits.get(splits.size() - 1).getUpperBound());
        assertTrue(splits.get(splits.size() - 1).isUpperInclusive());
        for (int index = 1; index < splits.size(); index++) {
            assertEquals(
                    splits.get(index - 1).getUpperBound(),
                    splits.get(index).getLowerBound());
            assertFalse(splits.get(index - 1).isUpperInclusive());
        }
        assertEquals(
                splits.size(),
                splits.stream().map(JdbcSourceSplit::splitId).collect(Collectors.toSet()).size());
    }

    @Test
    void appliesQueryTimeoutToSplitDiscoveryQuery() throws Exception {
        AtomicInteger configuredTimeout = new AtomicInteger();
        ResultSet resultSet =
                (ResultSet)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {ResultSet.class},
                                (proxy, method, args) -> {
                                    switch (method.getName()) {
                                        case "next":
                                            return true;
                                        case "getBigDecimal":
                                            return ((Integer) args[0]) == 1
                                                    ? BigDecimal.ONE
                                                    : BigDecimal.TEN;
                                        case "getLong":
                                            return 10L;
                                        default:
                                            return null;
                                    }
                                });
        PreparedStatement statement =
                (PreparedStatement)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {PreparedStatement.class},
                                (proxy, method, args) -> {
                                    if ("setQueryTimeout".equals(method.getName())) {
                                        configuredTimeout.set((Integer) args[0]);
                                        return null;
                                    }
                                    if ("executeQuery".equals(method.getName())) {
                                        return resultSet;
                                    }
                                    return null;
                                });
        Connection connection =
                (Connection)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {Connection.class},
                                (proxy, method, args) -> {
                                    if ("getSchema".equals(method.getName())) {
                                        return "public";
                                    }
                                    if ("getCatalog".equals(method.getName())) {
                                        return "orders_db";
                                    }
                                    if ("prepareStatement".equals(method.getName())) {
                                        return statement;
                                    }
                                    return null;
                                });
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT())
                        .primaryKey(Collections.singletonList("id"))
                        .build();

        JdbcSplitPlanner.plan(
                connection,
                new MySqlJdbcSourceDialect(),
                TableId.tableId("orders_db", "orders"),
                schema,
                1000,
                2,
                15);

        assertEquals(15, configuredTimeout.get());
    }

    @Test
    void capsSplitCountWithoutOverflowForVeryLargeTables() {
        TableId tableId = TableId.tableId("orders_db", "orders");
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT())
                        .primaryKey(Collections.singletonList("id"))
                        .build();

        List<JdbcSourceSplit> splits =
                JdbcSplitPlanner.createRangeSplits(
                        tableId,
                        schema,
                        "id",
                        BigDecimal.ONE,
                        BigDecimal.valueOf(100),
                        Long.MAX_VALUE,
                        1000,
                        2);

        assertEquals(8, splits.size());
    }

    @Test
    void emptyAndSingleValueTablesProduceOneSafeSplit() {
        TableId tableId = TableId.tableId("orders_db", "orders");
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT())
                        .primaryKey(Collections.singletonList("id"))
                        .build();

        List<JdbcSourceSplit> empty =
                JdbcSplitPlanner.createRangeSplits(
                        tableId, schema, "id", null, null, 0, 1000, 4);
        List<JdbcSourceSplit> single =
                JdbcSplitPlanner.createRangeSplits(
                        tableId,
                        schema,
                        "id",
                        BigDecimal.TEN,
                        BigDecimal.TEN,
                        1,
                        1000,
                        4);

        assertEquals(1, empty.size());
        assertEquals(1, single.size());
        assertTrue(single.get(0).isUpperInclusive());
    }
}
