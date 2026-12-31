package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.MetadataObject;

import java.util.List;

public interface Table extends MetadataObject {

    @Override
    default Type type() {
        return Type.TABLE;
    }

    List<Column> columns();

    List<Index> indexes();

    String comment();
}
