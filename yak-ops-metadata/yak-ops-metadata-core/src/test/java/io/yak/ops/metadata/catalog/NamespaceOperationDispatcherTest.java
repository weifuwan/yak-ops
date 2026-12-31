package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.NamespaceLevel;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NamespaceOperationDispatcherTest {

    @Test
    void rejectsCrossProjectAndCrossSourceRequestsBeforeCallingPlugin() {
        Namespace root = Namespace.root(1, 2);
        AtomicInteger calls = new AtomicInteger();
        NamespaceDispatcher dispatcher = new NamespaceOperationDispatcher(root, parent -> {
            calls.incrementAndGet();
            return Collections.singletonList(parent.child(NamespaceLevel.CATALOG, "internal"));
        });

        Assertions.assertThrows(IllegalArgumentException.class, () -> dispatcher.listNamespaces(Namespace.root(3, 2)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> dispatcher.listNamespaces(Namespace.root(1, 3)));
        Assertions.assertEquals(0, calls.get());
        Assertions.assertEquals(root.child(NamespaceLevel.CATALOG, "internal"), dispatcher.listNamespaces(root).get(0));
        Assertions.assertEquals(1, calls.get());
    }
}
