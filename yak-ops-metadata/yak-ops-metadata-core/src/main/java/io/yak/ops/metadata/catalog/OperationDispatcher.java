package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.Namespace;

import java.util.Objects;

/** Prevent an operation bound to one registration from accepting a different source's path. */
public abstract class OperationDispatcher<T> {

    private final Namespace root;
    private final T delegate;

    protected OperationDispatcher(Namespace root, T delegate) {
        if (!root.levels().isEmpty()) {
            throw new IllegalArgumentException("Expected a data source root");
        }
        this.root = root;
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public final Namespace root() {
        return root;
    }

    protected final T operations(Namespace namespace) {
        if (root.projectCode() != namespace.projectCode() || root.dataSourceId() != namespace.dataSourceId()) {
            throw new IllegalArgumentException("Namespace does not belong to this data source");
        }
        return delegate;
    }
}
