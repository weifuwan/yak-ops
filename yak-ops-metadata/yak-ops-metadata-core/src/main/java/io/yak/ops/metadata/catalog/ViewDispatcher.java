package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.rel.ViewCatalog;

public interface ViewDispatcher extends ViewCatalog {

    Namespace root();
}
