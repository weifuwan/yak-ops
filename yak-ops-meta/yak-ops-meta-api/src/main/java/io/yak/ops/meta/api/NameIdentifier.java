package io.yak.ops.meta.api;

import java.util.Objects;

import lombok.Value;

/** 由父命名空间和本级名称唯一定位对象。 */
@Value
public class NameIdentifier {

    Namespace namespace;
    String name;

    private NameIdentifier(Namespace namespace, String name) {
        this.namespace = Objects.requireNonNull(namespace, "namespace");
        this.name = Namespace.requireName(name);
    }

    public static NameIdentifier of(Namespace namespace, String name) {
        return new NameIdentifier(namespace, name);
    }

    public Namespace asNamespace() {
        return namespace.child(name);
    }
}
