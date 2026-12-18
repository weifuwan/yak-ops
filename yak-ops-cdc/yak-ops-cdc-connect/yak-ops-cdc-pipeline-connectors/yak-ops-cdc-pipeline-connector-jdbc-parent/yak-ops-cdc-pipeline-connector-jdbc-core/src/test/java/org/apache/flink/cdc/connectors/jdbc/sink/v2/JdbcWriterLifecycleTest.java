package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.cdc.connectors.jdbc.internal.converter.DefaultJdbcRowConverter;
import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;
import org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialect;
import org.apache.flink.connector.jdbc.JdbcExecutionOptions;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;
import org.apache.flink.connector.jdbc.internal.JdbcOutputSerializer;
import org.apache.flink.metrics.Counter;
import org.apache.flink.metrics.groups.SinkWriterMetricGroup;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Verifies the writer-level scheduler flushes table writers without per-table timers. */
class JdbcWriterLifecycleTest {

    private static final TableId TABLE = TableId.tableId("db", "orders");
    private static final Schema SCHEMA =
            Schema.newBuilder()
                    .physicalColumn("id", DataTypes.BIGINT().notNull())
                    .primaryKey("id")
                    .build();

    @Test
    void flushesOnOneWriterLevelSchedulerAndClosesTheProvider() throws Exception {
        CountDownLatch flushed = new CountDownLatch(1);
        AtomicInteger batchAttempts = new AtomicInteger();
        TrackingConnectionProvider provider = new TrackingConnectionProvider(flushed, batchAttempts);

        Sink.InitContext initContext = mock(Sink.InitContext.class);
        SinkWriterMetricGroup metricGroup = mock(SinkWriterMetricGroup.class);
        Counter committedRecords = mock(Counter.class);
        when(initContext.metricGroup()).thenReturn(metricGroup);
        when(metricGroup.counter("numCommittedRecords")).thenReturn(committedRecords);
        when(metricGroup.addGroup(anyString(), anyString())).thenReturn(metricGroup);
        when(metricGroup.counter(anyString())).thenReturn(committedRecords);

        JdbcSinkConfig sinkConfig =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost:3306/test")
                        .writeBatchSize(100)
                        .writeBatchIntervalMs(20)
                        .writeMaxRetries(0)
                        .build();
        JdbcExecutionOptions executionOptions =
                JdbcExecutionOptions.builder()
                        .withBatchSize(100)
                        .withBatchIntervalMs(20)
                        .withMaxRetries(0)
                        .build();

        JdbcWriter<String> writer =
                new JdbcWriter<>(
                        initContext,
                        executionOptions,
                        null,
                        provider,
                        JdbcOutputSerializer.<Object>of(null),
                        ignored -> new JdbcRowData[] {
                            new JdbcRowData(
                                    RowKind.INSERT, TABLE, SCHEMA, new Object[] {1L})
                        },
                        dialect(),
                        sinkConfig);

        writer.write("record", null);

        assertTrue(flushed.await(2, TimeUnit.SECONDS));
        writer.close();

        assertEquals(1, batchAttempts.get());
        assertEquals(1, provider.closeCalls);
    }

    private static JdbcDialect dialect() {
        return (JdbcDialect)
                Proxy.newProxyInstance(
                        JdbcWriterLifecycleTest.class.getClassLoader(),
                        new Class<?>[] {JdbcDialect.class},
                        (proxy, method, args) -> {
                            if (method.getName().equals("getUpsertStatement")) {
                                return "INSERT INTO orders (id) VALUES (?)";
                            }
                            if (method.getName().equals("getDeleteStatement")) {
                                return "DELETE FROM orders WHERE id = ?";
                            }
                            if (method.getName().equals("createRowConverter")) {
                                return new DefaultJdbcRowConverter();
                            }
                            throw new UnsupportedOperationException(method.getName());
                        });
    }

    private static final class TrackingConnectionProvider implements JdbcConnectionProvider {
        private final CountDownLatch flushed;
        private final AtomicInteger batchAttempts;
        private final Connection connection;
        private int closeCalls;

        private TrackingConnectionProvider(CountDownLatch flushed, AtomicInteger batchAttempts) {
            this.flushed = flushed;
            this.batchAttempts = batchAttempts;
            PreparedStatement statement =
                    (PreparedStatement)
                            Proxy.newProxyInstance(
                                    getClass().getClassLoader(),
                                    new Class<?>[] {PreparedStatement.class},
                                    (proxy, method, args) -> {
                                        if (method.getName().startsWith("set")
                                                || method.getName().equals("addBatch")
                                                || method.getName().equals("close")) {
                                            return null;
                                        }
                                        if (method.getName().equals("executeBatch")) {
                                            batchAttempts.incrementAndGet();
                                            flushed.countDown();
                                            return new int[] {1};
                                        }
                                        throw new UnsupportedOperationException(method.getName());
                                    });
            this.connection =
                    (Connection)
                            Proxy.newProxyInstance(
                                    getClass().getClassLoader(),
                                    new Class<?>[] {Connection.class},
                                    (proxy, method, args) -> {
                                        if (method.getName().equals("prepareStatement")) {
                                            return statement;
                                        }
                                        if (method.getName().equals("isClosed")) {
                                            return false;
                                        }
                                        if (method.getName().equals("isValid")) {
                                            return true;
                                        }
                                        if (method.getName().equals("close")) {
                                            return null;
                                        }
                                        throw new UnsupportedOperationException(method.getName());
                                    });
        }

        @Override
        public Connection getConnection() {
            return connection;
        }

        @Override
        public Properties getProperties() {
            return new Properties();
        }

        @Override
        public boolean isConnectionValid() throws SQLException {
            return true;
        }

        @Override
        public Connection getOrEstablishConnection() {
            return connection;
        }

        @Override
        public void closeConnection() {
            closeCalls++;
        }

        @Override
        public Connection reestablishConnection() {
            return connection;
        }
    }
}
