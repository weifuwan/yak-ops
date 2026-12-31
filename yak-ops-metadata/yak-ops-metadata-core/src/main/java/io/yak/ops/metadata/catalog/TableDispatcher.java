package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.rel.TableCatalog;

public interface TableDispatcher extends TableCatalog {

    Namespace root();
}
