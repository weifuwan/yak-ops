package io.yak.ops.meta.core;

import io.yak.ops.datasource2.core.connector.DataSourceManager;
import io.yak.ops.datasource2.core.connector.ProjectAccess;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;
import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.CatalogEditor;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.Schema;
import io.yak.ops.meta.api.SupportsSchemas;
import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.store.CatalogVersion;
import io.yak.ops.meta.api.store.MetadataObject;
import io.yak.ops.meta.api.store.MetadataStore;

import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.logging.Logger;

import lombok.RequiredArgsConstructor;

/** 权限检查在借用运行时之前执行。外部 DDL 和平台库没有共享事务。 */
@RequiredArgsConstructor
public final class MetadataDispatcher {

    private static final Logger LOG = Logger.getLogger(MetadataDispatcher.class.getName());

    private final DataSourceManager manager;
    private final DataSourceResolver resolver;
    private final ProjectAccess access;
    private final MetadataStore store;

    private DataSourceEntity resolve(long projectCode, long id) {
        DataSourceEntity entity = resolver.resolveAuthorized(projectCode, id);
        if (entity == null || !entity.isEnabled() || !Objects.equals(entity.getProjectCode(), projectCode)
                || !Objects.equals(entity.getId(), id)) {
            throw new SecurityException("数据源不存在、已停用或无权访问");
        }
        return entity;
    }

    private CatalogVersion version(DataSourceEntity entity) {
        return new CatalogVersion(entity.getProjectCode(), entity.getId(), entity.getVersion());
    }

    public <C, R> R dispatch(long projectCode, long id, Class<C> capability,
                             BiFunction<C, CatalogVersion, R> read) {
        if (CatalogEditor.class.isAssignableFrom(capability)) {
            throw new IllegalArgumentException("DDL 必须通过写操作入口调用");
        }
        DataSourceEntity entity = resolve(projectCode, id);
        CatalogVersion source = version(entity);
        R result = manager.withOperations(entity, capability, ops -> read.apply(ops, source));
        if (result instanceof Table) {
            Table table = (Table) result;
            NameIdentifier schema = table.getIdentifier().getNamespace().asIdentifier();
            Optional<MetadataObject> parent = store.find(source, schema.getName(), null, null);
            if (!parent.isPresent() || parent.get().isStale()) {
                Schema loaded = manager.withOperations(entity, SupportsSchemas.class, ops -> ops.loadSchema(schema));
                store.importSchema(source, loaded);
            }
            store.importTable(source, table);
        } else if (result instanceof Schema) {
            store.importSchema(source, (Schema) result);
        }
        return result;
    }

    public Optional<MetadataObject> findImported(long projectCode, long id, String schema, String table, String column) {
        return store.find(version(resolve(projectCode, id)), schema, table, column);
    }

    public void change(long projectCode, long id, Capability action, String schema, String table, String target,
                       BiConsumer<CatalogEditor, NameIdentifier> change) {
        String actor = access.authorize(projectCode, true);
        DataSourceEntity entity = resolve(projectCode, id);
        CatalogVersion source = version(entity);
        NameIdentifier database = NameIdentifier.of(source.namespace(), schema);
        NameIdentifier object = action == Capability.CREATE_SCHEMA || action == Capability.DROP_SCHEMA
                ? database : NameIdentifier.of(database.asNamespace(), table);
        manager.withOperations(entity, CatalogEditor.class, editor -> {
            if (!editor.capabilities().contains(action)) {
                throw new UnsupportedOperationException(entity.getProvider() + " 不支持 " + action);
            }
            change.accept(editor, object);
            return null;
        });
        try {
            store.recordChange(source, action, schema, table, target, actor);
        } catch (RuntimeException e) {
            LOG.severe("DDL 已提交但平台记录失败，project=" + projectCode + ", source=" + id
                    + ", action=" + action + ", actor=" + actor);
            throw new IllegalStateException("源端已接受 DDL，平台元数据未同步，请核对源端并重新加载，勿重复执行", e);
        }
    }
}
