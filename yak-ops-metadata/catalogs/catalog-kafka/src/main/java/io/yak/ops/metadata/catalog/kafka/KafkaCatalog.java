package io.yak.ops.metadata.catalog.kafka;

import io.yak.ops.metadata.MetadataObject;
import io.yak.ops.metadata.connector.BaseCatalog;
import io.yak.ops.metadata.connector.capability.Capability;

import java.util.Collections;

public final class KafkaCatalog extends BaseCatalog {

    public KafkaCatalog() {
        super("kafka", new Capability(Collections.emptyList(), false, MetadataObject.Type.TOPIC));
    }
}
