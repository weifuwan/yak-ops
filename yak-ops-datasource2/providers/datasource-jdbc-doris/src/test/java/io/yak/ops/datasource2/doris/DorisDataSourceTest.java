package io.yak.ops.datasource2.doris;

import io.yak.ops.datasource2.DataSourceProvider;
import io.yak.ops.datasource2.connector.PropertyEntry;
import io.yak.ops.datasource2.connector.capability.Capability;
import io.yak.ops.datasource2.connector.capability.CapabilityResult;

import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DorisDataSourceTest {

    @Test
    void discoversInstanceLevelDorisProviderWithoutADriver() {
        DataSourceProvider provider = ServiceLoader.load(DataSourceProvider.class, getClass().getClassLoader())
                .iterator().next();
        Assertions.assertEquals("jdbc-doris", provider.shortName());
        DorisDataSource doris = (DorisDataSource) provider;
        Assertions.assertEquals(CapabilityResult.SUPPORTED, doris.supports(Capability.SQL));
        Assertions.assertEquals(CapabilityResult.UNSUPPORTED, doris.supports(Capability.REMOTE_SHELL));
        Map<String, PropertyEntry> fields = doris.propertiesMetadata().entries().stream()
                .collect(Collectors.toMap(PropertyEntry::key, Function.identity()));
        Assertions.assertFalse(fields.get("database").required());
        Assertions.assertFalse(fields.containsKey("catalog"));
        Assertions.assertTrue(fields.get("password").sensitive());
    }
}
