package io.yak.ops.meta.api.rel;

import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Namespace;

import java.util.List;

/** 列表请求只读取标识，详情请求才加载字段。 */
public interface TableCatalog {

    List<NameIdentifier> listTables(Namespace schema);

    Table loadTable(NameIdentifier table);
}
