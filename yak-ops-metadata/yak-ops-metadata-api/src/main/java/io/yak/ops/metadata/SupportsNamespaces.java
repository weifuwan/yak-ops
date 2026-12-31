package io.yak.ops.metadata;

import java.util.List;

public interface SupportsNamespaces {

    List<Namespace> listNamespaces(Namespace parent);
}
