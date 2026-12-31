package io.yak.ops.metadata.connector;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.rel.Table;

import java.util.Objects;

public abstract class BaseTable implements Table {

    private final NameIdentifier identifier;

    protected BaseTable(NameIdentifier identifier) {
        this.identifier = Objects.requireNonNull(identifier, "identifier");
    }

    @Override
    public final NameIdentifier identifier() {
        return identifier;
    }
}
