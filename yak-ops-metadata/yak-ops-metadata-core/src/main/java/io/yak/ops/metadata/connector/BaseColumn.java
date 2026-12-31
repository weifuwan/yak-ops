package io.yak.ops.metadata.connector;

import io.yak.ops.metadata.rel.Column;
import io.yak.ops.metadata.rel.types.Type;

import java.util.Objects;

public abstract class BaseColumn implements Column {

    private final String name;
    private final Type type;

    protected BaseColumn(String name, Type type) {
        this.name = Objects.requireNonNull(name, "name");
        this.type = Objects.requireNonNull(type, "type");
    }

    @Override
    public final String name() {
        return name;
    }

    @Override
    public final Type dataType() {
        return type;
    }
}
