package io.yak.ops.datasource2.connector;

import io.yak.ops.datasource2.DataSourceProvider;
import io.yak.ops.datasource2.connector.capability.Capability;
import io.yak.ops.datasource2.connector.capability.CapabilityResult;

import java.util.EnumSet;
import java.util.Set;

/** ServiceLoader creates one descriptor per plugin, never one per user connection. */
public abstract class BaseDataSource implements DataSourceProvider, HasPropertyMetadata {

    private final String name;
    private final PropertiesMetadata properties;
    private final Set<Capability> capabilities;

    protected BaseDataSource(String name, PropertiesMetadata properties, Capability first, Capability... rest) {
        this.name = name;
        this.properties = properties;
        this.capabilities = EnumSet.of(first, rest);
    }

    @Override
    public final String shortName() {
        return name;
    }

    @Override
    public final PropertiesMetadata propertiesMetadata() {
        return properties;
    }

    public final CapabilityResult supports(Capability capability) {
        return capabilities.contains(capability) ? CapabilityResult.SUPPORTED : CapabilityResult.UNSUPPORTED;
    }
}
