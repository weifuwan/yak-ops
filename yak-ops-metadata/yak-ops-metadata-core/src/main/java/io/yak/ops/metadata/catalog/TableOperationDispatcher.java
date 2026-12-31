package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.rel.Table;
import io.yak.ops.metadata.rel.TableCatalog;

import java.util.List;

public final class TableOperationDispatcher extends OperationDispatcher<TableCatalog>
        implements
            TableDispatcher {

    public TableOperationDispatcher(Namespace root, TableCatalog delegate) {
        super(root, delegate);
    }

    @Override
    public List<NameIdentifier> listTables(Namespace namespace) {
        return operations(namespace).listTables(namespace);
    }

    @Override
    public Table loadTable(NameIdentifier identifier) {
        return operations(identifier.namespace()).loadTable(identifier);
    }
}
