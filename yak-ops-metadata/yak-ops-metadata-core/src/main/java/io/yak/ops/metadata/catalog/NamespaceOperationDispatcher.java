package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.SupportsNamespaces;

import java.util.List;

public final class NamespaceOperationDispatcher extends OperationDispatcher<SupportsNamespaces>
        implements
            NamespaceDispatcher {

    public NamespaceOperationDispatcher(Namespace root, SupportsNamespaces delegate) {
        super(root, delegate);
    }

    @Override
    public List<Namespace> listNamespaces(Namespace parent) {
        return operations(parent).listNamespaces(parent);
    }
}
