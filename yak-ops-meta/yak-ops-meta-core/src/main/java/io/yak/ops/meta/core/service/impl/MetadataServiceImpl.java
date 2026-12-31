package io.yak.ops.meta.core.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.CatalogEditor;
import io.yak.ops.meta.api.MetadataService;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Schema;
import io.yak.ops.meta.api.SupportsCapabilities;
import io.yak.ops.meta.api.SupportsSchemas;
import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.rel.TableCatalog;
import io.yak.ops.meta.api.rel.TableChange;
import io.yak.ops.meta.api.rel.TableDefinition;
import io.yak.ops.meta.api.store.MetadataObject;
import io.yak.ops.meta.core.MetadataDispatcher;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class MetadataServiceImpl extends BaseServiceImpl implements MetadataService {

    private final MetadataDispatcher dispatcher;

    public MetadataServiceImpl(MetadataDispatcher dispatcher) {
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public List<NameIdentifier> listSchemas(long projectCode, long dataSourceId) {
        return dispatcher.dispatch(projectCode, dataSourceId, SupportsSchemas.class, (ops, source) -> ops.listSchemas(source.namespace()));
    }

    @Override
    public Schema loadSchema(long projectCode, long dataSourceId, String schema) {
        return dispatcher.dispatch(projectCode, dataSourceId, SupportsSchemas.class,
                (ops, catalog) -> ops.loadSchema(NameIdentifier.of(catalog.namespace(), schema)));
    }

    @Override
    public List<NameIdentifier> listTables(long projectCode, long dataSourceId, String schema) {
        return dispatcher.dispatch(projectCode, dataSourceId, TableCatalog.class,
                (ops, catalog) -> ops.listTables(catalog.namespace().child(schema)));
    }

    @Override
    public Table loadTable(long projectCode, long dataSourceId, String schema, String table) {
        return dispatcher.dispatch(projectCode, dataSourceId, TableCatalog.class,
                (ops, catalog) -> ops.loadTable(NameIdentifier.of(catalog.namespace().child(schema), table)));
    }

    @Override
    public Set<Capability> capabilities(long projectCode, long id) {
        return dispatcher.dispatch(projectCode, id, SupportsCapabilities.class, (ops, source) -> ops.capabilities());
    }

    @Override
    public Optional<MetadataObject> findImported(long projectCode, long id, String schema, String table, String column) {
        return dispatcher.findImported(projectCode, id, schema, table, column);
    }

    @Override
    public void createSchema(long projectCode, long id, String schema) {
        dispatcher.change(projectCode, id, Capability.CREATE_SCHEMA, schema, null, null, CatalogEditor::createSchema);
    }

    @Override
    public void dropSchema(long projectCode, long id, String schema) {
        dispatcher.change(projectCode, id, Capability.DROP_SCHEMA, schema, null, null, CatalogEditor::dropSchema);
    }

    @Override
    public void createTable(long projectCode, long id, String schema, String table, TableDefinition definition) {
        dispatcher.change(projectCode, id, Capability.CREATE_TABLE, schema, table, null,
                (editor, ident) -> editor.createTable(ident, definition));
    }

    @Override
    public void alterTable(long projectCode, long id, String schema, String table, TableChange change) {
        Capability action = Capability.valueOf(change.getAction().name());
        String target = change.getColumn() == null ? change.getName() : change.getColumn().getName();
        dispatcher.change(projectCode, id, action, schema, table, target,
                (editor, ident) -> editor.alterTable(ident, change));
    }

    @Override
    public void dropTable(long projectCode, long id, String schema, String table) {
        dispatcher.change(projectCode, id, Capability.DROP_TABLE, schema, table, null, CatalogEditor::dropTable);
    }
}
