package io.yak.ops.metadata.meta;

import io.yak.ops.metadata.NameIdentifier;

public interface TableEntity {

    long id();

    NameIdentifier identifier();

    long version();
}
