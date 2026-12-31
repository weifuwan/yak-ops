package io.yak.ops.metadata.storage;

import io.yak.ops.metadata.NameIdentifier;
import io.yak.ops.metadata.Namespace;
import io.yak.ops.metadata.meta.ColumnEntity;
import io.yak.ops.metadata.meta.NamespaceEntity;
import io.yak.ops.metadata.meta.TableEntity;
import io.yak.ops.metadata.meta.ViewEntity;

import java.util.List;
import java.util.Optional;

/** Storage port for metadata identities. The registration and its credentials stay in datasource2. */
public interface EntityStore {

    Optional<NamespaceEntity> findNamespace(Namespace namespace);

    Optional<TableEntity> findTable(NameIdentifier identifier);

    Optional<ViewEntity> findView(NameIdentifier identifier);

    List<ColumnEntity> listColumns(NameIdentifier table);

    void saveNamespace(NamespaceEntity namespace);

    void saveTable(TableEntity table, List<ColumnEntity> columns);

    void saveView(ViewEntity view);
}
