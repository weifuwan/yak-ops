package io.yak.ops.metadata;

import java.util.Objects;

/** An address in a source, independent of a table's storage identity. */
public final class NameIdentifier {

    private final Namespace namespace;
    private final String name;

    private NameIdentifier(Namespace namespace, String name) {
        this.namespace = Objects.requireNonNull(namespace, "namespace");
        this.name = requireName(name);
    }

    public static NameIdentifier of(Namespace namespace, String name) {
        return new NameIdentifier(namespace, name);
    }

    static String requireName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("An object or namespace name is required");
        }
        return name;
    }

    public Namespace namespace() {
        return namespace;
    }

    public String name() {
        return name;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof NameIdentifier)) {
            return false;
        }
        NameIdentifier that = (NameIdentifier) other;
        return namespace.equals(that.namespace) && name.equals(that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(namespace, name);
    }
}
