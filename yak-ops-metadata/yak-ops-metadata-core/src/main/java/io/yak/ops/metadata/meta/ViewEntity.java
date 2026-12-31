package io.yak.ops.metadata.meta;

import io.yak.ops.metadata.NameIdentifier;

public interface ViewEntity {

    long id();

    NameIdentifier identifier();

    long version();
}
