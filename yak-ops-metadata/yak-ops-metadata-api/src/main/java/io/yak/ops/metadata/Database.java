package io.yak.ops.metadata;

public interface Database extends MetadataObject {

    @Override
    default Type type() {
        return Type.DATABASE;
    }

    String comment();
}
