package io.yak.ops.meta.api.store;

import io.yak.ops.meta.api.Namespace;

import lombok.Value;

/** 快照写入时须匹配本次读取使用的数据源版本。 */
@Value
public class CatalogVersion {

    long projectCode;
    long dataSourceId;
    long version;

    public Namespace namespace() {
        return Namespace.of(Long.toString(projectCode), Long.toString(dataSourceId));
    }
}
