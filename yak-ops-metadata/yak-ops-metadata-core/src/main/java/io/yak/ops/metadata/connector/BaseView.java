package io.yak.ops.metadata.connector;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.rel.View;

import java.util.Objects;

public abstract class BaseView implements View {

    private final NameIdentifier identifier;

    protected BaseView(NameIdentifier identifier) {
        this.identifier = Objects.requireNonNull(identifier, "identifier");
    }

    @Override
    public final NameIdentifier identifier() {
        return identifier;
    }
}
