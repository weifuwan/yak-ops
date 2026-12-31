package io.yak.ops.metadata;

import java.util.List;
import java.util.Set;

/** A plugin's directory shape. Native engine catalogs are levels inside a Namespace. */
public interface Catalog {

    List<NamespaceLevel> namespaceLevels();

    Set<MetadataObject.Type> objectTypes();

    boolean supportsNestedNamespaces();
}
