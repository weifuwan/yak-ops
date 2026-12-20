package org.apache.flink.cdc.composer.utils;

import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.CoreOptions;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectorClassLoadingPolicyTest {

    @Test
    void discoveryAndFlinkShareOnlyFrameworkTypes() {
        Configuration configuration = new Configuration();
        ConnectorClassLoadingPolicy.configure(configuration);
        assertEquals("child-first", configuration.get(CoreOptions.CLASSLOADER_RESOLVE_ORDER));
        List<String> prefixes = Arrays.asList(CoreOptions.getParentFirstLoaderPatterns(configuration));
        for (String name :
                List.of(
                        "org.apache.flink.cdc.common.factories.Factory",
                        "org.apache.flink.cdc.runtime.serializer.event.EventSerializer",
                        "org.apache.flink.connector.base.source.reader.SourceReaderBase")) {
            assertTrue(ConnectorClassLoadingPolicy.isParentFirst(name));
            assertTrue(prefixes.stream().anyMatch(name::startsWith));
        }
        for (String name :
                List.of(
                        "org.apache.flink.cdc.connectors.mysql.source.MySqlSource",
                        "org.apache.flink.connector.jdbc.JdbcExecutionOptions",
                        "io.debezium.connector.mysql.MySqlConnection")) {
            assertFalse(ConnectorClassLoadingPolicy.isParentFirst(name));
            assertFalse(prefixes.stream().anyMatch(name::startsWith));
        }
    }
}
