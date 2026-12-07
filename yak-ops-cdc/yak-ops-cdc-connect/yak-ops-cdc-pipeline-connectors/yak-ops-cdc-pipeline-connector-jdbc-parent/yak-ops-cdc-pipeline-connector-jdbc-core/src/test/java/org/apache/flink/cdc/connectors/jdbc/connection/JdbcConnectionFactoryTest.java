package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class JdbcConnectionFactoryTest {

    @Test
    void closesBeforeFirstConnectionAndAllowsRepeatedClose() {
        JdbcConnectionFactory factory = new JdbcConnectionFactory(config());
        assertDoesNotThrow(factory::close);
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
