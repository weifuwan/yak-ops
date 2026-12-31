package io.yak.ops.meta.api;

import io.yak.ops.meta.api.rel.Table;

import java.util.List;

/** 项目范围内的只读元数据入口，调用方无需持有数据源配置和 JDBC 连接。 */
public interface MetadataService {

    List<NameIdentifier> listSchemas(long projectCode, long dataSourceId);

    Schema loadSchema(long projectCode, long dataSourceId, String schema);

    List<NameIdentifier> listTables(long projectCode, long dataSourceId, String schema);

    Table loadTable(long projectCode, long dataSourceId, String schema, String table);
}
