package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ConnectionPoolIdTest {

    @Test
    void separatesPoolsForDifferentDatabasesOnTheSameServer() {
        JdbcSinkConfig first =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost:3306/first")
                        .username("yak")
                        .build();
        JdbcSinkConfig second =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost:3306/second")
                        .username("yak")
                        .build();

        assertNotEquals(
                JdbcConnectionPoolFactory.getPoolId(first, "mysql"),
                JdbcConnectionPoolFactory.getPoolId(second, "mysql"));
    }
}
