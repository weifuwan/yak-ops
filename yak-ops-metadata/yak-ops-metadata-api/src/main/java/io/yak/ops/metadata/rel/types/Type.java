package io.yak.ops.metadata.rel.types;

/** Includes size and precision when the backend type is parameterized. */
public interface Type {

    Types family();

    String displayName();
}
