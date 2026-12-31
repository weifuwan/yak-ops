package io.yak.ops.datasource2.core.store;

import io.yak.ops.datasource2.core.meta.DataSourceEntity;
import io.yak.ops.datasource2.core.meta.DataSourceInfo;

import java.util.List;

/** 按项目存取配置，更新和删除必须检查调用方读取时的版本。 */
public interface DataSourceStore {

    List<DataSourceInfo> list(long projectCode, long offset, int limit);

    void insert(DataSourceEntity entity);

    DataSourceEntity get(long projectCode, long id);

    void update(DataSourceEntity replacement, long expectedVersion);

    void delete(long projectCode, long id, long expectedVersion, String actor);
}
