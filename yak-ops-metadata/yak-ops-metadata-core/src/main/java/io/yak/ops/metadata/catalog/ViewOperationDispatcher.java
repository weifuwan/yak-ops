package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.rel.View;
import io.yak.ops.metadata.rel.ViewCatalog;

import java.util.List;

public final class ViewOperationDispatcher extends OperationDispatcher<ViewCatalog>
        implements
            ViewDispatcher {

    public ViewOperationDispatcher(Namespace root, ViewCatalog delegate) {
        super(root, delegate);
    }

    @Override
    public List<NameIdentifier> listViews(Namespace namespace) {
        return operations(namespace).listViews(namespace);
    }

    @Override
    public View loadView(NameIdentifier identifier) {
        return operations(identifier.namespace()).loadView(identifier);
    }
}
