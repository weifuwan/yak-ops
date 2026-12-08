package org.apache.flink.cdc.connectors.doris.sink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.yak.ops.cdc.common.metrics.DataSyncExecutionMetricsRegistry;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.cdc.common.data.GenericRecordData;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.MetricGroup;
import org.apache.flink.metrics.SimpleCounter;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DorisBatchMetricsSinkWriterTest {

    private static final String JOB_ID = "doris-batch-writer-test";
    private static final TableId ORDERS = TableId.tableId("target_db", "orders");
    private static final TableId CUSTOMERS = TableId.tableId("target_db", "customers");

    @BeforeEach
    void startExecutionMetrics() {
        DataSyncExecutionMetricsRegistry.start(JOB_ID);
    }

    @AfterEach
    void clearExecutionMetrics() {
        DataSyncExecutionMetricsRegistry.remove(JOB_ID);
    }

    @Test
    void publishesPerTableRowsOnlyAfterSuccessfulFlush() throws Exception {
        TestMetricGroup metrics = new TestMetricGroup();
        RecordingWriter delegate = new RecordingWriter();
        DorisBatchMetricsSinkWriter<Event> writer =
                new DorisBatchMetricsSinkWriter<>(delegate, metrics.root(), JOB_ID);

        writer.write(insert(ORDERS), null);
        writer.write(insert(ORDERS), null);
        writer.write(insert(CUSTOMERS), null);

        assertEquals(0L, metrics.count("/numCommittedRecords"));
        assertEquals(0L, metrics.count("/namespace=/schema=target_db/table=orders/numCommittedRecords"));
        assertEquals(0L, metrics.count("/namespace=/schema=target_db/table=customers/numCommittedRecords"));

        writer.flush(true);

        assertEquals(3L, metrics.count("/numCommittedRecords"));
        assertEquals(2L, metrics.count("/namespace=/schema=target_db/table=orders/numCommittedRecords"));
        assertEquals(1L, metrics.count("/namespace=/schema=target_db/table=customers/numCommittedRecords"));
        assertEquals(3L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
        assertEquals(2L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.namespace..schema.target_db.table.orders.numCommittedRecords"));
        assertEquals(1, delegate.flushes);
    }

    @Test
    void doesNotPublishPendingRowsWhenDorisFlushFails() throws Exception {
        TestMetricGroup metrics = new TestMetricGroup();
        RecordingWriter delegate = new RecordingWriter();
        DorisBatchMetricsSinkWriter<Event> writer =
                new DorisBatchMetricsSinkWriter<>(delegate, metrics.root(), JOB_ID);
        writer.write(insert(ORDERS), null);
        delegate.failFlush = true;

        assertThrows(IOException.class, () -> writer.flush(true));
        assertEquals(0L, metrics.count("/numCommittedRecords"));
        assertEquals(0L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
        assertEquals(0L, metrics.count("/namespace=/schema=target_db/table=orders/numCommittedRecords"));

        delegate.failFlush = false;
        writer.flush(true);
        assertEquals(1L, metrics.count("/numCommittedRecords"));
        assertEquals(1L, metrics.count("/namespace=/schema=target_db/table=orders/numCommittedRecords"));
        assertEquals(1L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
    }

    @Test
    void recordsCommittedRowsWithoutMetricGroup() throws Exception {
        RecordingWriter delegate = new RecordingWriter();
        DorisBatchMetricsSinkWriter<Event> writer =
                new DorisBatchMetricsSinkWriter<>(delegate, null, JOB_ID);
        writer.write(insert(ORDERS), null);
        writer.flush(true);
        assertEquals(1L, DataSyncExecutionMetricsRegistry.snapshot(JOB_ID)
                .get("yakOps.execution.numCommittedRecords"));
    }

    private static DataChangeEvent insert(TableId tableId) {
        return DataChangeEvent.insertEvent(tableId, new GenericRecordData(0));
    }

    private static final class RecordingWriter implements SinkWriter<Event> {
        private int flushes;
        private boolean failFlush;

        @Override
        public void write(Event element, Context context) {}

        @Override
        public void flush(boolean endOfInput) throws IOException {
            if (failFlush) {
                throw new IOException("Doris flush failed");
            }
            flushes++;
        }

        @Override
        public void close() {}
    }

    private static final class TestMetricGroup {
        private final Map<String, SimpleCounter> counters = new HashMap<>();

        private MetricGroup root() {
            return group("");
        }

        private long count(String path) {
            Counter counter = counters.get(path);
            return counter == null ? 0L : counter.getCount();
        }

        private MetricGroup group(String path) {
            return (MetricGroup) Proxy.newProxyInstance(
                    MetricGroup.class.getClassLoader(),
                    new Class<?>[] {MetricGroup.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "addGroup":
                                String name = String.valueOf(args[0]);
                                String value = args.length > 1 ? String.valueOf(args[1]) : "";
                                return group(path + "/" + name + "=" + value);
                            case "counter":
                                String metricName = String.valueOf(args[0]);
                                return counters.computeIfAbsent(
                                        path + "/" + metricName, ignored -> new SimpleCounter());
                            case "toString":
                                return path;
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "equals":
                                return proxy == args[0];
                            default:
                                return null;
                        }
                    });
        }
    }
}
