package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;

import java.util.List;

public interface TableCatalog {

    List<NameIdentifier> listTables(Namespace namespace);

    Table loadTable(NameIdentifier identifier);
}
