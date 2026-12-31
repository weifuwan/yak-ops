package io.yak.ops.metadata.listener;

import io.yak.ops.metadata.Namespace;

@FunctionalInterface
public interface NamespaceEventDispatcher {

    void onNamespaceLoaded(Namespace namespace);
}
