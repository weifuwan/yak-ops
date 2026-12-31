package io.yak.ops.metadata.catalog.iceberg;

import io.yak.ops.metadata.MetadataObject;
import io.yak.ops.metadata.NamespaceLevel;
import io.yak.ops.metadata.connector.BaseCatalog;
import io.yak.ops.metadata.connector.capability.Capability;

import java.util.Collections;

public final class IcebergCatalog extends BaseCatalog {

    public IcebergCatalog() {
        super("iceberg", new Capability(Collections.singletonList(NamespaceLevel.NAMESPACE), true,
                MetadataObject.Type.TABLE, MetadataObject.Type.VIEW));
    }
}
