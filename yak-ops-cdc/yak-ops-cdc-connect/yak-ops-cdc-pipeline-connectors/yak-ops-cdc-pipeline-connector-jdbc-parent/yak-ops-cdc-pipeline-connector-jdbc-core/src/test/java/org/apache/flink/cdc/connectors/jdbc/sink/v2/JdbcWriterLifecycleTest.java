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

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Covers the shared connection across table eviction, schema changes, retries and shutdown. */
class JdbcWriterLifecycleTest {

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

        try (JdbcWriter<JdbcRowData> writer = writer(provider, 20, 0)) {
            writer.write(insert("orders"), null);
            assertTrue(flushed.await(2, TimeUnit.SECONDS));
        }

        assertEquals(1, batchAttempts.get());
        assertEquals(1, provider.closeCalls);
    }

    @Test
    void evictionAndSchemaChangesCloseOnlyTableStatements() throws Exception {
        AtomicInteger batches = new AtomicInteger();
        TrackingConnectionProvider provider =
                new TrackingConnectionProvider(new CountDownLatch(0), batches);
        JdbcWriter<JdbcRowData> writer = writer(provider, 0, 0);
        for (int i = 0; i < 300; i++) {
            writer.write(insert("t" + i), null);
        }
        assertEquals(298, batches.get());
        writer.flush(false);
        assertEquals(300, batches.get());
        writer.write(
                new JdbcRowData(
                        RowKind.SCHEMA_CHANGE, TableId.tableId("db", "t299"), SCHEMA, new Object[0]),
                null);
        writer.write(insert("t299"), null);
        assertEquals(0, provider.closeCalls);

        writer.flush(true);
        assertEquals(301, batches.get());
        assertEquals(1, provider.closeCalls);
        writer.close();
        writer.close();
        assertEquals(1, provider.closeCalls);
    }

    @Test
    void reconnectRebindsOtherBufferedTablesEvenWithOnlyOneRetry() throws Exception {
        JdbcConnectionProvider provider = mock(JdbcConnectionProvider.class);
        Connection first = mock(Connection.class);
        Connection second = mock(Connection.class);
        PreparedStatement failed = mock(PreparedStatement.class);
        PreparedStatement stale = mock(PreparedStatement.class);
        PreparedStatement recovered = mock(PreparedStatement.class);
        PreparedStatement rebound = mock(PreparedStatement.class);
        AtomicReference<Connection> active = new AtomicReference<>(first);
        when(provider.getOrEstablishConnection()).thenAnswer(call -> active.get());
        when(provider.getConnection()).thenAnswer(call -> active.get());
        when(provider.reestablishConnection())
                .thenAnswer(call -> {
                    active.set(second);
                    return second;
                });
        // Each table prepares one upsert and one delete.
        when(first.prepareStatement(anyString())).thenReturn(failed, failed, stale, stale);
        when(second.prepareStatement(anyString())).thenReturn(recovered, recovered, rebound, rebound);
        when(failed.executeBatch()).thenThrow(new SQLException("lost connection"));

        try (JdbcWriter<JdbcRowData> writer = writer(provider, 0, 1)) {
            writer.write(insert("orders"), null);
            writer.write(insert("customers"), null);
            writer.flush(false);
        }

        verify(provider).reestablishConnection();
        verify(stale, never()).executeBatch();
        verify(recovered).executeBatch();
        verify(rebound).executeBatch();
        verify(provider).closeConnection();
    }

    @Test
    void finalFlushFailureStillReleasesTheConnectionOnce() throws Exception {
        JdbcConnectionProvider provider = mock(JdbcConnectionProvider.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(provider.getOrEstablishConnection()).thenReturn(connection);
        when(provider.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeBatch()).thenThrow(new SQLException("flush failure"));

        JdbcWriter<JdbcRowData> writer = writer(provider, 0, 0);
        writer.write(insert("orders"), null);
        assertThrows(IOException.class, () -> writer.flush(true));
        writer.close();
        verify(statement).executeBatch();
        verify(provider).closeConnection();
    }

    private static JdbcRowData insert(String table) {
        return new JdbcRowData(RowKind.INSERT, TableId.tableId("db", table), SCHEMA, new Object[] {1L});
    }

    private static JdbcWriter<JdbcRowData> writer(
            JdbcConnectionProvider provider, int interval, int retries) {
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
                        .connectionPoolSize(1)
                        .writeMaxOpenTables(2)
                        .writeBatchSize(100)
                        .writeBatchIntervalMs(interval)
                        .writeMaxRetries(retries)
                        .build();
        JdbcExecutionOptions executionOptions =
                JdbcExecutionOptions.builder()
                        .withBatchSize(100)
                        .withBatchIntervalMs(interval)
                        .withMaxRetries(retries)
                        .build();

        return new JdbcWriter<>(
                initContext,
                executionOptions,
                null,
                provider,
                JdbcOutputSerializer.<Object>of(null),
                row -> new JdbcRowData[] {row},
                dialect(),
                sinkConfig);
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
