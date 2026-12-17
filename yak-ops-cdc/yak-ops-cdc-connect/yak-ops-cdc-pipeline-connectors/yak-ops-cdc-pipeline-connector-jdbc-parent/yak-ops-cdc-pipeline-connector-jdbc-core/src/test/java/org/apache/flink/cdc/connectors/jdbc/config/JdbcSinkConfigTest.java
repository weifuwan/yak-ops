package org.apache.flink.cdc.connectors.jdbc.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Resource bound configuration of the JDBC DML writer. */
class JdbcSinkConfigTest {

    @Test
    void defaultsMatchThePublishedSinkOptions() {
        JdbcSinkConfig config =
                new JdbcSinkConfig.Builder().connUrl("jdbc:mysql://localhost:3306").build();

        assertEquals(Duration.ofSeconds(30), config.getConnectTimeout());
        assertEquals(3, config.getConnectMaxRetries());
        assertEquals(20, config.getConnectionPoolSize());
        assertEquals(1000L, config.getWriteBatchIntervalMs());
        assertEquals(512, config.getWriteBatchSize());
        assertEquals(32, config.getWriteMaxOpenTables());
        assertEquals(3, config.getWriteMaxRetries());
    }

    @Test
    void validatesExplicitTableWriterBound() {
        JdbcSinkConfig config =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost:3306")
                        .writeMaxOpenTables(3)
                        .build();
        assertEquals(3, config.getWriteMaxOpenTables());
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().writeMaxOpenTables(0));
    }

    @Test
    void validatesPoolTimeoutAndBatchOptions() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().connectionPoolSize(0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().connectTimeout(Duration.ofMillis(100)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().connectMaxRetries(-1));
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().writeBatchIntervalMs(-1));
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().writeBatchSize(-1));
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().writeMaxRetries(-1));
    }

    @Test
    void allowsDisablingSizeBasedFlushes() {
        JdbcSinkConfig config =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost:3306")
                        .writeBatchSize(0)
                        .build();
        assertEquals(0, config.getWriteBatchSize());
    }

    @Test
    void defaultValueFailurePolicyDefaultsToFailAndValidatesValues() {
        JdbcSinkConfig defaults =
                new JdbcSinkConfig.Builder().connUrl("jdbc:mysql://localhost:3306").build();
        assertEquals("FAIL", defaults.getDefaultValueFailurePolicy());

        JdbcSinkConfig omit =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost:3306")
                        .defaultValueFailurePolicy("omit_with_warning")
                        .build();
        assertEquals("OMIT_WITH_WARNING", omit.getDefaultValueFailurePolicy());
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSinkConfig.Builder()
                                .defaultValueFailurePolicy("IGNORE")
                                .build());
    }

    @Test
    void rejectsMissingOrInvalidJdbcUrl() {
        assertThrows(IllegalArgumentException.class, () -> new JdbcSinkConfig.Builder().build());
        assertThrows(
                IllegalArgumentException.class,
                () -> new JdbcSinkConfig.Builder().connUrl("mysql://localhost:3306").build());
    }
}
