package io.yak.ops.metadata.catalog.jdbc;

import io.yak.ops.metadata.MetadataObject;
import io.yak.ops.metadata.NamespaceLevel;
import io.yak.ops.metadata.connector.capability.Capability;

import java.util.Arrays;

public class JdbcCatalogCapability extends Capability {

    public JdbcCatalogCapability(NamespaceLevel... levels) {
        super(Arrays.asList(levels), false, MetadataObject.Type.TABLE, MetadataObject.Type.VIEW);
    }
}
