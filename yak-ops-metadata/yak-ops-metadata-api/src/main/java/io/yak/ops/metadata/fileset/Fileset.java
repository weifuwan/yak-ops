package io.yak.ops.metadata.fileset;

import io.yak.ops.metadata.MetadataObject;

import java.net.URI;

public interface Fileset extends MetadataObject {

    @Override
    default Type type() {
        return Type.FILESET;
    }

    URI location();
}
