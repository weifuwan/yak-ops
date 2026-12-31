package io.yak.ops.metadata.listener;

import io.yak.ops.metadata.NameIdentifier;

@FunctionalInterface
public interface TableEventDispatcher {

    void onTableLoaded(NameIdentifier table);
}
