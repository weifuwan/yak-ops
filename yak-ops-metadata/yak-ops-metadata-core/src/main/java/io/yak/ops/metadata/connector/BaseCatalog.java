package io.yak.ops.metadata.connector;

import io.yak.ops.metadata.CatalogProvider;
import io.yak.ops.metadata.connector.capability.Capability;

/** Stateless provider. A catalog descriptor never owns a database connection. */
public abstract class BaseCatalog implements CatalogProvider {

    private final String name;
    private final Capability capability;

    protected BaseCatalog(String name, Capability capability) {
        this.name = name;
        this.capability = capability;
    }

    @Override
    public final String shortName() {
        return name;
    }

    @Override
    public final Capability catalog() {
        return capability;
    }
}
