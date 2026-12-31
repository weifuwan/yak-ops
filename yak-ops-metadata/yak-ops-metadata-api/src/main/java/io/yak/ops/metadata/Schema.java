package io.yak.ops.metadata;

public interface Schema extends MetadataObject {

    @Override
    default Type type() {
        return Type.SCHEMA;
    }

    String comment();
}
