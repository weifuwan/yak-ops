package io.yak.ops.meta.core;

import io.yak.ops.datasource2.core.meta.DataSourceEntity;

/** 由宿主提供。每次调用须校验当前用户的项目权限及数据源读权限，并返回最新配置。 */
@FunctionalInterface
public interface DataSourceResolver {

    DataSourceEntity resolveAuthorized(long projectCode, long dataSourceId);
}
