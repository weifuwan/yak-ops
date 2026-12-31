package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;

import java.util.List;

public interface ViewCatalog {

    List<NameIdentifier> listViews(Namespace namespace);

    View loadView(NameIdentifier identifier);
}
