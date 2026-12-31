package io.yak.ops.metadata.meta;

import io.yak.ops.metadata.rel.Column;

public interface ColumnEntity {

    long id();

    long tableId();

    Column column();
}
