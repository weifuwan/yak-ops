package io.yak.ops.meta.core;

import io.yak.ops.datasource2.core.connector.DataSourceManager;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;
import io.yak.ops.meta.api.Namespace;

import java.util.Objects;
import java.util.function.BiFunction;

/** 权限解析先于实例借用，命中运行时缓存也必须重新校验归属。 */
public final class MetadataDispatcher {

    private final DataSourceManager manager;
    private final DataSourceResolver resolver;

    public MetadataDispatcher(DataSourceManager manager, DataSourceResolver resolver) {
        this.manager = Objects.requireNonNull(manager, "manager");
        this.resolver = Objects.requireNonNull(resolver, "resolver");
    }

    public <C, R> R dispatch(long projectCode, long dataSourceId, Class<C> capability,
                             BiFunction<C, Namespace, R> operation) {
        DataSourceEntity entity = resolver.resolveAuthorized(projectCode, dataSourceId);
        if (entity == null || !Objects.equals(entity.getProjectCode(), projectCode)
                || !Objects.equals(entity.getId(), dataSourceId)) {
            throw new SecurityException("数据源不存在或无权访问");
        }
        Namespace catalog = Namespace.of(Long.toString(projectCode), Long.toString(dataSourceId));
        return manager.withOperations(entity, capability, ops -> operation.apply(ops, catalog));
    }
}
