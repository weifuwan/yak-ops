package io.yak.ops.meta.api;

import io.yak.ops.meta.api.rel.TableChange;
import io.yak.ops.meta.api.rel.TableDefinition;

/** 写能力独立于只读 Catalog，避免要求只读插件实现 DDL。 */
public interface CatalogEditor extends SupportsCapabilities {

    void createSchema(NameIdentifier schema);

    void dropSchema(NameIdentifier schema);

    void createTable(NameIdentifier table, TableDefinition definition);

    void alterTable(NameIdentifier table, TableChange change);

    void dropTable(NameIdentifier table);
}
