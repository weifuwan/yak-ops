package io.yak.ops.meta.core.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.meta.api.MetadataService;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Schema;
import io.yak.ops.meta.api.SupportsSchemas;
import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.rel.TableCatalog;
import io.yak.ops.meta.core.MetadataDispatcher;

import java.util.List;
import java.util.Objects;

public final class MetadataServiceImpl extends BaseServiceImpl implements MetadataService {

    private final MetadataDispatcher dispatcher;

    public MetadataServiceImpl(MetadataDispatcher dispatcher) {
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public List<NameIdentifier> listSchemas(long projectCode, long dataSourceId) {
        return dispatcher.dispatch(projectCode, dataSourceId, SupportsSchemas.class, SupportsSchemas::listSchemas);
    }

    @Override
    public Schema loadSchema(long projectCode, long dataSourceId, String schema) {
        return dispatcher.dispatch(projectCode, dataSourceId, SupportsSchemas.class,
                (ops, catalog) -> ops.loadSchema(NameIdentifier.of(catalog, schema)));
    }

    @Override
    public List<NameIdentifier> listTables(long projectCode, long dataSourceId, String schema) {
        return dispatcher.dispatch(projectCode, dataSourceId, TableCatalog.class,
                (ops, catalog) -> ops.listTables(catalog.child(schema)));
    }

    @Override
    public Table loadTable(long projectCode, long dataSourceId, String schema, String table) {
        return dispatcher.dispatch(projectCode, dataSourceId, TableCatalog.class,
                (ops, catalog) -> ops.loadTable(NameIdentifier.of(catalog.child(schema), table)));
    }
}
