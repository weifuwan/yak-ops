package io.yak.ops.metadata.connector;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Schema;

import java.util.Objects;

public abstract class BaseSchema implements Schema {

    private final NameIdentifier identifier;

    protected BaseSchema(NameIdentifier identifier) {
        this.identifier = Objects.requireNonNull(identifier, "identifier");
    }

    @Override
    public final NameIdentifier identifier() {
        return identifier;
    }
}
