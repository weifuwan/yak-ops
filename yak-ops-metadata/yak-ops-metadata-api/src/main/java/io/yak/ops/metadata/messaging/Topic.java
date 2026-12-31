package io.yak.ops.metadata.messaging;

import io.yak.ops.metadata.MetadataObject;

public interface Topic extends MetadataObject {

    @Override
    default Type type() {
        return Type.TOPIC;
    }

    int partitions();
}
