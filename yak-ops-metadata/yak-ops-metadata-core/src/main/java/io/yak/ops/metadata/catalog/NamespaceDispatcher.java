package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.SupportsNamespaces;

public interface NamespaceDispatcher extends SupportsNamespaces {

    Namespace root();
}
