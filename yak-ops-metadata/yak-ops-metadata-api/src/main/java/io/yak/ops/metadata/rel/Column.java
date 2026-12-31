package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.rel.types.Type;

public interface Column {

    String name();

    Type dataType();

    boolean nullable();

    String comment();
}
