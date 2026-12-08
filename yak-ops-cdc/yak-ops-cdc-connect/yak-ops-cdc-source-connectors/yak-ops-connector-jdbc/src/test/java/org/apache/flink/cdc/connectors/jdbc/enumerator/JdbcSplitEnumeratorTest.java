package org.apache.flink.cdc.connectors.jdbc.enumerator;

import org.apache.flink.api.connector.source.SplitEnumeratorContext;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;
import org.apache.flink.metrics.groups.SplitEnumeratorMetricGroup;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JdbcSplitEnumeratorTest {

    @Test
    void assignsOneSplitPerReaderRequestAndSignalsEndOfInput() {
        List<Assignment> assignments = new ArrayList<>();
        List<Integer> noMoreSplits = new ArrayList<>();
        SplitEnumeratorContext<JdbcSourceSplit> context =
                context(assignments, noMoreSplits);
        JdbcSourceSplit first = split("orders-0");
        JdbcSourceSplit second = split("orders-1");
        JdbcEnumeratorState restored =
                new JdbcEnumeratorState(List.of(first, second), Collections.emptyMap(), true);
        JdbcSourceConfig config =
                new JdbcSourceConfig(
                        "jdbc:test://localhost/inventory",
                        "example.Driver",
                        "",
                        "",
                        List.of("inventory.orders"),
                        1000,
                        100000,
                        2);
        JdbcSplitEnumerator enumerator = new JdbcSplitEnumerator(context, config, restored);

        enumerator.start();
        enumerator.handleSplitRequest(0, "reader-0");
        enumerator.handleSplitRequest(1, "reader-1");

        assertEquals(2, assignments.size());
        assertEquals("orders-0", assignments.get(0).split.splitId());
        assertEquals(0, assignments.get(0).reader);
        assertEquals("orders-1", assignments.get(1).split.splitId());
        assertEquals(1, assignments.get(1).reader);

        enumerator.handleSplitRequest(0, "reader-0");
        enumerator.handleSplitRequest(1, "reader-1");
        enumerator.handleSplitRequest(0, "reader-0");

        assertEquals(List.of(0, 1), noMoreSplits);
    }

    @Test
    void assignsWaitingReadersWhenSplitDiscoveryCompletes() {
        List<Assignment> assignments = new ArrayList<>();
        List<Integer> noMoreSplits = new ArrayList<>();
        AtomicReference<BiConsumer<List<JdbcSourceSplit>, Throwable>> completion =
                new AtomicReference<>();
        SplitEnumeratorContext<JdbcSourceSplit> context =
                context(assignments, noMoreSplits, completion);
        JdbcSourceConfig config =
                new JdbcSourceConfig(
                        "jdbc:test://localhost/inventory",
                        "example.Driver",
                        "",
                        "",
                        List.of("inventory.orders"),
                        1000,
                        100000,
                        1);
        JdbcSplitEnumerator enumerator = new JdbcSplitEnumerator(context, config, null);

        enumerator.start();
        enumerator.handleSplitRequest(0, "reader-0");

        assertEquals(0, assignments.size());

        completion.get().accept(List.of(split("orders-0")), null);

        assertEquals(1, assignments.size());
        assertEquals("orders-0", assignments.get(0).split.splitId());
        assertEquals(0, assignments.get(0).reader);
    }

    private static JdbcSourceSplit split(String id) {
        return new JdbcSourceSplit(
                id,
                TableId.tableId("inventory", "orders"),
                null,
                "id",
                BigDecimal.ZERO,
                BigDecimal.TEN,
                true,
                null);
    }

    private static SplitEnumeratorContext<JdbcSourceSplit> context(
            List<Assignment> assignments, List<Integer> noMoreSplits) {
        return context(assignments, noMoreSplits, null);
    }

    @SuppressWarnings("unchecked")
    private static SplitEnumeratorContext<JdbcSourceSplit> context(
            List<Assignment> assignments,
            List<Integer> noMoreSplits,
            AtomicReference<BiConsumer<List<JdbcSourceSplit>, Throwable>> completion) {
        SplitEnumeratorMetricGroup metricGroup =
                (SplitEnumeratorMetricGroup)
                        Proxy.newProxyInstance(
                                JdbcSplitEnumeratorTest.class.getClassLoader(),
                                new Class<?>[] {SplitEnumeratorMetricGroup.class},
                                (proxy, method, args) -> {
                                    if ("addGroup".equals(method.getName())) {
                                        return proxy;
                                    }
                                    return defaultValue(method.getReturnType());
                                });
        return (SplitEnumeratorContext<JdbcSourceSplit>)
                Proxy.newProxyInstance(
                        JdbcSplitEnumeratorTest.class.getClassLoader(),
                        new Class<?>[] {SplitEnumeratorContext.class},
                        (proxy, method, args) -> {
                            switch (method.getName()) {
                                case "metricGroup":
                                    return metricGroup;
                                case "assignSplit":
                                    assignments.add(
                                            new Assignment(
                                                    (JdbcSourceSplit) args[0],
                                                    (Integer) args[1]));
                                    return null;
                                case "signalNoMoreSplits":
                                    noMoreSplits.add((Integer) args[0]);
                                    return null;
                                case "callAsync":
                                    if (completion != null) {
                                        completion.set(
                                                (BiConsumer<List<JdbcSourceSplit>, Throwable>)
                                                        args[1]);
                                    }
                                    return null;
                                default:
                                    return defaultValue(method.getReturnType());
                            }
                        });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0F;
        }
        return 0D;
    }

    private static final class Assignment {
        private final JdbcSourceSplit split;
        private final int reader;

        private Assignment(JdbcSourceSplit split, int reader) {
            this.split = split;
            this.reader = reader;
        }
    }
}
