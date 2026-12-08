package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class JdbcConnectionFactoryTest {

    @Test
    void closesBeforeFirstConnectionAndAllowsRepeatedClose() {
        JdbcConnectionFactory factory = new JdbcConnectionFactory(config());
        assertDoesNotThrow(factory::close);
        assertDoesNotThrow(factory::close);
    }

    @Test
    void createsTableProvidersWithoutOpeningConnections() {
        JdbcConnectionFactory factory = new JdbcConnectionFactory(config());
        JdbcConnectionProvider provider = factory.createConnectionProvider();

        assertNull(provider.getConnection());
        assertNotNull(provider.getProperties());
        assertDoesNotThrow(provider::closeConnection);
        assertDoesNotThrow(factory::close);
    }

    @Test
    void remainsSerializableBeforePoolInitialization() throws Exception {
        JdbcConnectionFactory factory = new JdbcConnectionFactory(config());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(factory);
        }
        assertNotNull(bytes.toByteArray());
    }

    private static JdbcSinkConfig config() {
        return new JdbcSinkConfig.Builder()
                .connUrl("jdbc:mysql://localhost:3306/test")
                .username("yak")
                .password("secret")
                .build();
    }
}
