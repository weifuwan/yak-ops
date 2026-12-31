package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.MetadataObject;

import java.util.List;

public interface View extends MetadataObject {

    @Override
    default Type type() {
        return Type.VIEW;
    }

    List<Column> columns();

    String definition();
}
