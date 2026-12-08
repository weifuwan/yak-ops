package org.apache.flink.cdc.connectors.jdbc.enumerator;

import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;
import org.apache.flink.metrics.Gauge;
import org.apache.flink.metrics.MetricGroup;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JdbcSourceEnumeratorMetricsTest {

    @Test
    void restoresPerTableMetricsWhenAReaderFinishesAnUnregisteredSplit() {
        List<Map<String, Gauge<?>>> groups = new ArrayList<>();
        Map<String, Gauge<?>> root = new HashMap<>();
        groups.add(root);
        JdbcSourceEnumeratorMetrics metrics =
                new JdbcSourceEnumeratorMetrics(metricGroup(root, groups));
        TableId tableId = TableId.tableId("inventory", "orders");

        metrics.markFinished("orders-0", tableId);

        assertGauge(root, "numSnapshotSplitsProcessed", 1L);
        assertGauge(root, "numSnapshotSplitsRemaining", 0L);
        assertGauge(root, "numSnapshotSplitsFinished", 1L);

        Map<String, Gauge<?>> table =
                groups.stream()
                        .filter(group -> group.containsKey("numSnapshotSplitsFinished"))
                        .filter(group -> group != root)
                        .findFirst()
                        .orElseThrow();
        assertGauge(table, "numSnapshotSplitsProcessed", 1L);
        assertGauge(table, "numSnapshotSplitsRemaining", 0L);
        assertGauge(table, "numSnapshotSplitsFinished", 1L);
    }

    private static MetricGroup metricGroup(
            Map<String, Gauge<?>> gauges, List<Map<String, Gauge<?>>> groups) {
        return (MetricGroup)
                Proxy.newProxyInstance(
                        JdbcSourceEnumeratorMetricsTest.class.getClassLoader(),
                        new Class<?>[] {MetricGroup.class},
                        (proxy, method, args) -> {
                            if ("gauge".equals(method.getName())) {
                                gauges.put((String) args[0], (Gauge<?>) args[1]);
                                return null;
                            }
                            if ("addGroup".equals(method.getName())) {
                                Map<String, Gauge<?>> child = new HashMap<>();
                                groups.add(child);
                                return metricGroup(child, groups);
                            }
                            return null;
                        });
    }

    private static void assertGauge(
            Map<String, Gauge<?>> gauges, String name, long expected) {
        assertEquals(expected, ((Number) gauges.get(name).getValue()).longValue());
    }
}
