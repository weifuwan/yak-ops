package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.cdc.common.event.CreateTableEvent;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.config.JdbcSourceConfig;
import org.apache.flink.cdc.connectors.jdbc.split.JdbcSourceSplit;
import org.apache.flink.connector.base.source.reader.splitreader.SplitsAddition;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcSplitReaderConnectionTest {

    @Test
    void reusesOneConnectionAcrossSuccessfulSplits() throws Exception {
        TestDriver.CONNECTIONS.set(0);
        TestDriver.CLOSED_CONNECTIONS.set(0);
        TestDriver.PREPARED_STATEMENTS.set(0);
        TestDriver.FETCH_SIZE_CALLS.set(0);
        TestDriver.QUERY_TIMEOUT_CALLS.set(0);

        JdbcSourceConfig config =
                new JdbcSourceConfig(
                        "jdbc:yak-test://localhost/inventory",
                        TestDriver.class.getName(),
                        "",
                        "",
                        List.of("public.orders"),
                        200,
                        16,
                        1000,
                        3,
                        1);
        JdbcSplitReader reader = new JdbcSplitReader(config);
        TableId tableId = TableId.tableId("public", "orders");
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("name", DataTypes.STRING())
                        .build();
        JdbcSourceSplit first = split("orders-0", tableId, schema);
        JdbcSourceSplit second = split("orders-1", tableId, schema);
        reader.handleSplitsChanges(new SplitsAddition<>(List.of(first, second)));

        assertSplitBatch(reader.fetch(), "orders-0");
        assertTrue(reader.fetch().finishedSplits().contains("orders-0"));
        assertSplitBatch(reader.fetch(), "orders-1");
        assertTrue(reader.fetch().finishedSplits().contains("orders-1"));

        assertEquals(1, TestDriver.CONNECTIONS.get());
        assertEquals(2, TestDriver.PREPARED_STATEMENTS.get());
        assertEquals(2, TestDriver.FETCH_SIZE_CALLS.get());
        assertEquals(2, TestDriver.QUERY_TIMEOUT_CALLS.get());

        reader.close();

        assertEquals(1, TestDriver.CLOSED_CONNECTIONS.get());
    }

    private static JdbcSourceSplit split(String id, TableId tableId, Schema schema) {
        return new JdbcSourceSplit(id, tableId, schema, null, null, null, false, null);
    }

    private static void assertSplitBatch(JdbcRecords records, String splitId) {
        assertEquals(splitId, records.nextSplit());
        assertTrue(records.nextRecordFromSplit().getEvent() instanceof CreateTableEvent);
        assertTrue(records.nextRecordFromSplit().getEvent() instanceof DataChangeEvent);
        assertNull(records.nextRecordFromSplit());
    }

    public static final class TestDriver implements Driver {

        private static final AtomicInteger CONNECTIONS = new AtomicInteger();
        private static final AtomicInteger CLOSED_CONNECTIONS = new AtomicInteger();
        private static final AtomicInteger PREPARED_STATEMENTS = new AtomicInteger();
        private static final AtomicInteger FETCH_SIZE_CALLS = new AtomicInteger();
        private static final AtomicInteger QUERY_TIMEOUT_CALLS = new AtomicInteger();

        static {
            try {
                DriverManager.registerDriver(new TestDriver());
            } catch (SQLException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        @Override
        public Connection connect(String url, Properties info) throws SQLException {
            if (!acceptsURL(url)) {
                return null;
            }
            CONNECTIONS.incrementAndGet();
            AtomicBoolean closed = new AtomicBoolean();
            DatabaseMetaData metadata =
                    (DatabaseMetaData)
                            Proxy.newProxyInstance(
                                    getClass().getClassLoader(),
                                    new Class<?>[] {DatabaseMetaData.class},
                                    (proxy, method, args) -> {
                                        switch (method.getName()) {
                                            case "getDatabaseProductName":
                                                return "Yak Test";
                                            case "getIdentifierQuoteString":
                                                return "\"";
                                            case "supportsCatalogsInTableDefinitions":
                                            case "supportsSchemasInTableDefinitions":
                                                return false;
                                            default:
                                                return defaultValue(method.getReturnType());
                                        }
                                    });
            return (Connection)
                    Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[] {Connection.class},
                            (proxy, method, args) -> {
                                switch (method.getName()) {
                                    case "setReadOnly":
                                    case "setAutoCommit":
                                    case "commit":
                                    case "rollback":
                                        return null;
                                    case "isClosed":
                                        return closed.get();
                                    case "isValid":
                                        return !closed.get();
                                    case "close":
                                        if (closed.compareAndSet(false, true)) {
                                            CLOSED_CONNECTIONS.incrementAndGet();
                                        }
                                        return null;
                                    case "getMetaData":
                                        return metadata;
                                    case "getSchema":
                                        return "public";
                                    case "getCatalog":
                                        return "inventory";
                                    case "prepareStatement":
                                        PREPARED_STATEMENTS.incrementAndGet();
                                        return statement();
                                    default:
                                        return defaultValue(method.getReturnType());
                                }
                            });
        }

        private static PreparedStatement statement() {
            return (PreparedStatement)
                    Proxy.newProxyInstance(
                            TestDriver.class.getClassLoader(),
                            new Class<?>[] {PreparedStatement.class},
                            (proxy, method, args) -> {
                                switch (method.getName()) {
                                    case "setFetchSize":
                                        FETCH_SIZE_CALLS.incrementAndGet();
                                        return null;
                                    case "setQueryTimeout":
                                        QUERY_TIMEOUT_CALLS.incrementAndGet();
                                        return null;
                                    case "executeQuery":
                                        return resultSet();
                                    default:
                                        return defaultValue(method.getReturnType());
                                }
                            });
        }

        private static ResultSet resultSet() {
            AtomicBoolean consumed = new AtomicBoolean();
            return (ResultSet)
                    Proxy.newProxyInstance(
                            TestDriver.class.getClassLoader(),
                            new Class<?>[] {ResultSet.class},
                            (proxy, method, args) -> {
                                switch (method.getName()) {
                                    case "next":
                                        return consumed.compareAndSet(false, true);
                                    case "getString":
                                        return "row";
                                    default:
                                        return defaultValue(method.getReturnType());
                                }
                            });
        }

        @Override
        public boolean acceptsURL(String url) {
            return url != null && url.startsWith("jdbc:yak-test:");
        }

        @Override
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }

        @Override
        public int getMajorVersion() {
            return 1;
        }

        @Override
        public int getMinorVersion() {
            return 0;
        }

        @Override
        public boolean jdbcCompliant() {
            return false;
        }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }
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
}
