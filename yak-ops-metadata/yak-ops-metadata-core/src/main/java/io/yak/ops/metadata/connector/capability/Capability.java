package io.yak.ops.metadata.connector.capability;

import io.yak.ops.metadata.Catalog;
import io.yak.ops.metadata.MetadataObject;
import io.yak.ops.metadata.NamespaceLevel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Namespace layout and object kinds, shared by all registrations of one provider. */
public class Capability implements Catalog {

    private final List<NamespaceLevel> levels;
    private final boolean nested;
    private final Set<MetadataObject.Type> types;

    public Capability(List<NamespaceLevel> levels, boolean nested,
                      MetadataObject.Type first, MetadataObject.Type... rest) {
        this.levels = Collections.unmodifiableList(new ArrayList<>(levels));
        this.nested = nested;
        this.types = Collections.unmodifiableSet(EnumSet.of(first, rest));
    }

    @Override
    public final List<NamespaceLevel> namespaceLevels() {
        return levels;
    }

    @Override
    public final Set<MetadataObject.Type> objectTypes() {
        return types;
    }

    @Override
    public final boolean supportsNestedNamespaces() {
        return nested;
    }

    public final CapabilityResult supports(MetadataObject.Type kind) {
        return types.contains(kind) ? CapabilityResult.SUPPORTED : CapabilityResult.UNSUPPORTED;
    }
}
