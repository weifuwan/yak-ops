package org.apache.flink.cdc.connectors.jdbc.config;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JdbcSourceConfigTest {

    @Test
    void keepsDriverFetchAndReaderBatchSizesIndependent() {
        JdbcSourceConfig config =
                new JdbcSourceConfig(
                        "jdbc:test://localhost/inventory",
                        "example.Driver",
                        "",
                        "",
                        Collections.singletonList("inventory.orders"),
                        500,
                        256,
                        10000,
                        30,
                        2);

        assertEquals(500, config.getFetchSize());
        assertEquals(256, config.getBatchSize());
        assertEquals(10000, config.getSplitSize());
        assertEquals(30, config.getQueryTimeoutSeconds());
    }

    @Test
    void rejectsInvalidReadBatchSettings() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSourceConfig(
                                "jdbc:test://localhost/inventory",
                                "example.Driver",
                                "",
                                "",
                                Collections.singletonList("inventory.orders"),
                                0,
                                256,
                                10000,
                                0,
                                2));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSourceConfig(
                                "jdbc:test://localhost/inventory",
                                "example.Driver",
                                "",
                                "",
                                Collections.singletonList("inventory.orders"),
                                1000,
                                0,
                                10000,
                                0,
                                2));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSourceConfig(
                                "jdbc:test://localhost/inventory",
                                "example.Driver",
                                "",
                                "",
                                Collections.singletonList("inventory.orders"),
                                1000,
                                1024,
                                10000,
                                -1,
                                2));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSourceConfig(
                                "jdbc:test://localhost/inventory",
                                "example.Driver",
                                "",
                                "",
                                Collections.singletonList("inventory.orders"),
                                1000,
                                1024,
                                10000,
                                86401,
                                2));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSourceConfig(
                                "jdbc:test://localhost/inventory",
                                "example.Driver",
                                "",
                                "",
                                Collections.singletonList("inventory.orders"),
                                100001,
                                1024,
                                10000,
                                0,
                                2));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new JdbcSourceConfig(
                                "jdbc:test://localhost/inventory",
                                "example.Driver",
                                "",
                                "",
                                Collections.singletonList("inventory.orders"),
                                1000,
                                1024,
                                10000,
                                0,
                                129));
    }
}
