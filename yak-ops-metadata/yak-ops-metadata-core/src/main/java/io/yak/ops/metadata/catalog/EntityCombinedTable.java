package io.yak.ops.metadata.catalog;

import io.yak.ops.metadata.meta.TableEntity;
import io.yak.ops.metadata.rel.Table;

/** Joins the source description with its registered identity at the same address. */
public final class EntityCombinedTable {

    private final Table table;
    private final TableEntity entity;

    public EntityCombinedTable(Table table, TableEntity entity) {
        if (!table.identifier().equals(entity.identifier())) {
            throw new IllegalArgumentException("Table and registration paths differ");
        }
        this.table = table;
        this.entity = entity;
    }

    public Table table() {
        return table;
    }

    public TableEntity entity() {
        return entity;
    }
}
