package io.yak.ops.meta.core;

import io.yak.ops.datasource2.core.connector.DataSourceManager;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;

import lombok.RequiredArgsConstructor;

/** 只读取已注册且启用的数据源。每次请求都从存储解析最新版本。 */
@RequiredArgsConstructor
public final class ManagedDataSourceResolver implements DataSourceResolver {

    private final DataSourceManager manager;

    @Override
    public DataSourceEntity resolveAuthorized(long projectCode, long dataSourceId) {
        return manager.resolve(projectCode, dataSourceId, false);
    }
}
