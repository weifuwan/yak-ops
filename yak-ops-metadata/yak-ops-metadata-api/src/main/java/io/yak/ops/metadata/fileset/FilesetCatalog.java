package io.yak.ops.metadata.fileset;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;

import java.util.List;

public interface FilesetCatalog {

    List<NameIdentifier> listFilesets(Namespace namespace);

    Fileset loadFileset(NameIdentifier identifier);
}
