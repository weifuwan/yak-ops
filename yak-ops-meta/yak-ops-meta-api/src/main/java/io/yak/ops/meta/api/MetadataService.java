package io.yak.ops.meta.api;

import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.rel.TableChange;
import io.yak.ops.meta.api.rel.TableDefinition;
import io.yak.ops.meta.api.store.MetadataObject;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 项目范围内的元数据入口，调用方无需持有数据源配置和 JDBC 连接。 */
public interface MetadataService {

    List<NameIdentifier> listSchemas(long projectCode, long dataSourceId);

    Schema loadSchema(long projectCode, long dataSourceId, String schema);

    List<NameIdentifier> listTables(long projectCode, long dataSourceId, String schema);

    Table loadTable(long projectCode, long dataSourceId, String schema, String table);

    Set<Capability> capabilities(long projectCode, long dataSourceId);

    Optional<MetadataObject> findImported(long projectCode, long dataSourceId, String schema, String table, String column);

    void createSchema(long projectCode, long dataSourceId, String schema);

    void dropSchema(long projectCode, long dataSourceId, String schema);

    void createTable(long projectCode, long dataSourceId, String schema, String table, TableDefinition definition);

    void alterTable(long projectCode, long dataSourceId, String schema, String table, TableChange change);

    void dropTable(long projectCode, long dataSourceId, String schema, String table);
}
