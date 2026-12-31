package io.yak.ops.datasource2.storage;

import io.yak.ops.datasource2.meta.DataSourceEntity;

import java.util.List;
import java.util.Optional;

public interface DataSourceStore {

    Optional<DataSourceEntity> find(long projectCode, long dataSourceId);

    List<DataSourceEntity> list(long projectCode);

    void insert(DataSourceEntity entity);

    void update(DataSourceEntity entity, long expectedVersion);

    void delete(long projectCode, long dataSourceId, long expectedVersion);
}
