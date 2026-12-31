package io.yak.ops.meta.api.store;

import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.Schema;
import io.yak.ops.meta.api.rel.Table;

import java.util.Optional;

public interface MetadataStore {

    void importSchema(CatalogVersion source, Schema schema);

    void importTable(CatalogVersion source, Table table);

    Optional<MetadataObject> find(CatalogVersion source, String schema, String table, String column);

    void recordChange(CatalogVersion source, Capability action, String schema, String table, String target, String actor);
}
