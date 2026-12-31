package io.yak.ops.datasource2.core.store;

import io.yak.ops.datasource2.core.meta.DataSourceEntity;
import io.yak.ops.datasource2.core.meta.DataSourceInfo;

import java.util.Collections;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

public final class InMemoryDataSourceStore implements DataSourceStore {

    private final Map<Long, Map<Long, DataSourceEntity>> projects = new HashMap<>();

    @Override
    public synchronized List<DataSourceInfo> list(long projectCode, long offset, int limit) {
        return projects.getOrDefault(projectCode, Collections.emptyMap()).values().stream()
                .sorted(Comparator.comparing(DataSourceEntity::getId))
                .skip(offset).limit(limit).map(DataSourceInfo::from).collect(Collectors.toList());
    }

    @Override
    public synchronized void insert(DataSourceEntity entity) {
        Map<Long, DataSourceEntity> sources =
                projects.computeIfAbsent(entity.getProjectCode(), key -> new HashMap<>());
        if (sources.containsKey(entity.getId())) {
            throw new IllegalArgumentException("数据源 ID 已存在");
        }
        checkName(sources, entity);
        sources.put(entity.getId(), entity);
    }

    private void checkName(Map<Long, DataSourceEntity> sources, DataSourceEntity entity) {
        for (DataSourceEntity other : sources.values()) {
            if (!other.getId().equals(entity.getId()) && other.getName().equals(entity.getName())) {
                throw new IllegalArgumentException("项目内数据源名称重复");
            }
        }
    }

    @Override
    public synchronized DataSourceEntity get(long projectCode, long id) {
        Map<Long, DataSourceEntity> sources = projects.get(projectCode);
        DataSourceEntity entity = sources == null ? null : sources.get(id);
        if (entity == null) {
            throw new NoSuchElementException("未找到项目数据源");
        }
        return entity;
    }

    @Override
    public synchronized void update(DataSourceEntity entity, long expectedVersion) {
        checkVersion(entity.getProjectCode(), entity.getId(), expectedVersion);
        Map<Long, DataSourceEntity> sources = projects.get(entity.getProjectCode());
        checkName(sources, entity);
        sources.put(entity.getId(), entity);
    }

    @Override
    public synchronized void delete(long projectCode, long id, long expectedVersion, String actor) {
        checkVersion(projectCode, id, expectedVersion);
        Map<Long, DataSourceEntity> sources = projects.get(projectCode);
        sources.remove(id);
        if (sources.isEmpty()) {
            projects.remove(projectCode);
        }
    }

    private void checkVersion(long projectCode, long id, long expectedVersion) {
        if (get(projectCode, id).getVersion() != expectedVersion) {
            throw new ConcurrentModificationException("数据源配置已变更");
        }
    }
}
