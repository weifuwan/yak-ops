package io.yak.ops.datasource2.storage;

import io.yak.ops.datasource2.meta.DataSourceEntity;

import java.util.List;
import java.util.Optional;

/** The host enforces project/name uniqueness and atomic version checks on update and delete. */
public interface DataSourceStore {

    long nextId();

    Optional<DataSourceEntity> find(long projectCode, long dataSourceId);

    List<DataSourceEntity> list(long projectCode);

    void insert(DataSourceEntity entity);

    void update(DataSourceEntity entity, long expectedVersion);

    void delete(long projectCode, long dataSourceId, long expectedVersion);
}
