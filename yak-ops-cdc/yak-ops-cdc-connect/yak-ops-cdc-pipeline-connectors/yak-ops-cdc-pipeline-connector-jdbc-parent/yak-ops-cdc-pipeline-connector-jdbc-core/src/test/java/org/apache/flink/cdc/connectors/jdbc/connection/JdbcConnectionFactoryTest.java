package org.apache.flink.cdc.connectors.jdbc.connection;

import org.apache.flink.cdc.connectors.jdbc.config.JdbcSinkConfig;
import org.apache.flink.connector.jdbc.datasource.connections.JdbcConnectionProvider;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void createsProvidersWithoutOpeningConnections() {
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

    @Test
    void enablesBatchRewriteOnlyForBatchedMySqlWriters() {
        JdbcSinkConfig mysql = config();
        assertEquals("true", writerProperties(mysql).getProperty("rewriteBatchedStatements"));
        Properties catalog =
                new JdbcConnectionFactory(mysql).createConnectionProvider().getProperties();
        assertNull(catalog.getProperty("rewriteBatchedStatements"));

        JdbcSinkConfig postgres =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:postgresql://localhost:5432/test")
                        .build();
        assertNull(writerProperties(postgres).getProperty("rewriteBatchedStatements"));

        JdbcSinkConfig single =
                new JdbcSinkConfig.Builder().connUrl(mysql.getConnUrl()).writeBatchSize(1).build();
        assertNull(writerProperties(single).getProperty("rewriteBatchedStatements"));
    }

    @Test
    void honorsExplicitRewriteSettingsInUrlAndDriverProperties() {
        JdbcSinkConfig urlOverride =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost/test?useSSL=true&rewriteBatchedStatements=false")
                        .build();
        assertNull(writerProperties(urlOverride).getProperty("rewriteBatchedStatements"));

        Properties properties = new Properties();
        properties.setProperty("rewriteBatchedStatements", "false");
        properties.setProperty("connectTimeout", "5000");
        JdbcSinkConfig custom =
                new JdbcSinkConfig.Builder()
                        .connUrl("jdbc:mysql://localhost/test")
                        .jdbcProperties(properties)
                        .build();
        assertEquals(properties, writerProperties(custom));
    }

    private static Properties writerProperties(JdbcSinkConfig config) {
        return JdbcConnectionFactory.forWriter(config).createConnectionProvider().getProperties();
    }

    private static JdbcSinkConfig config() {
        return new JdbcSinkConfig.Builder()
                .connUrl("jdbc:mysql://localhost:3306/test")
                .username("yak")
                .password("secret")
                .build();
    }
}
