package io.yak.ops.datasource2.core.connector;

import io.yak.ops.datasource2.core.meta.AuditInfo;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;
import io.yak.ops.datasource2.core.meta.DataSourceInfo;
import io.yak.ops.datasource2.core.store.DataSourceStore;
import io.yak.ops.datasource2.core.store.InMemoryDataSourceStore;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

import lombok.Value;

/**
 * 在进程内按项目和数据源隔离运行时。失效只阻止新的借用，
 * 已经进入回调的请求退出后再释放旧实例。
 */
public final class DataSourceManager implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(DataSourceManager.class.getName());

    private final Map<Key, Entry> entries = new HashMap<>();
    private boolean closed;

    private final DataSourceStore store;
    private final ProjectAccess access;
    private final LongSupplier ids;
    private final Path pluginRoot;

    public DataSourceManager(ProjectAccess access) {
        this(new InMemoryDataSourceStore(), access, new AtomicLong()::incrementAndGet, null);
    }

    public DataSourceManager(DataSourceStore store, ProjectAccess access, LongSupplier ids, Path pluginRoot) {
        this.store = Objects.requireNonNull(store, "store");
        this.access = Objects.requireNonNull(access, "access");
        this.ids = Objects.requireNonNull(ids, "ids");
        this.pluginRoot = pluginRoot;
    }

    public DataSourceInfo createDataSource(long projectCode, String name, String provider, String comment,
                                           Map<String, String> properties) {
        String user = access.authorize(projectCode, true);
        DataSourceEntity entity = DataSourceEntity.builder().projectCode(projectCode).id(ids.getAsLong())
                .name(name).provider(provider).comment(comment).properties(properties)
                .auditInfo(AuditInfo.create(user)).build();
        validate(entity, true);
        store.insert(entity);
        audit("CREATE", entity, user);
        return DataSourceInfo.from(entity);
    }

    public List<DataSourceInfo> listDataSources(long projectCode, int pageNo, int pageSize) {
        access.authorize(projectCode, false);
        if (pageNo < 1 || pageSize < 1) {
            throw new IllegalArgumentException("页码和分页大小必须为正整数");
        }
        return store.list(projectCode, (long) (pageNo - 1) * pageSize, pageSize);
    }

    public DataSourceInfo loadDataSource(long projectCode, long id) {
        access.authorize(projectCode, false);
        return DataSourceInfo.from(store.get(projectCode, id));
    }

    /** 仅供宿主内部元数据调度使用，外部接口只返回 DataSourceInfo。 */
    public DataSourceEntity resolve(long projectCode, long id, boolean write) {
        access.authorize(projectCode, write);
        DataSourceEntity current = store.get(projectCode, id);
        if (!current.isEnabled()) {
            invalidate(projectCode, id);
            throw new IllegalStateException("数据源已停用");
        }
        return current;
    }

    /** 更新时省略的配置项沿用原值，允许显式传入空密码。 */
    public DataSourceInfo updateDataSource(long projectCode, long id, long version, String name,
                                           String comment, Map<String, String> changes) {
        String user = access.authorize(projectCode, true);
        DataSourceEntity old = checked(projectCode, id, version);
        Map<String, String> config = new HashMap<>(old.getProperties());
        changes.forEach((key, value) -> {
            if (value == null) {
                config.remove(key);
            } else {
                config.put(key, value);
            }
        });
        DataSourceEntity next = old.toBuilder().name(name).comment(comment).properties(config)
                .version(version + 1).auditInfo(old.getAuditInfo().modifiedBy(user)).build();
        validate(next, next.isEnabled() && !config.equals(old.getProperties()));
        return replace(next, version, "UPDATE", user);
    }

    public DataSourceInfo setEnabled(long projectCode, long id, long version, boolean enabled) {
        String user = access.authorize(projectCode, true);
        DataSourceEntity old = checked(projectCode, id, version);
        if (old.isEnabled() == enabled) {
            return DataSourceInfo.from(old);
        }
        DataSourceEntity next = old.toBuilder().enabled(enabled).version(version + 1)
                .auditInfo(old.getAuditInfo().modifiedBy(user)).build();
        if (enabled) {
            validate(next, true);
        }
        return replace(next, version, enabled ? "ENABLE" : "DISABLE", user);
    }

    public void dropDataSource(long projectCode, long id, long version) {
        String user = access.authorize(projectCode, true);
        DataSourceEntity old = checked(projectCode, id, version);
        store.delete(projectCode, id, version, user);
        invalidate(projectCode, id);
        audit("DROP", old, user);
    }

    private DataSourceEntity checked(long projectCode, long id, long version) {
        DataSourceEntity current = store.get(projectCode, id);
        if (current.getVersion() != version) {
            throw new ConcurrentModificationException("数据源已变更，请刷新");
        }
        return current;
    }

    private DataSourceInfo replace(DataSourceEntity next, long version, String action, String user) {
        store.update(next, version);
        invalidate(next.getProjectCode(), next.getId());
        audit(action, next, user);
        return DataSourceInfo.from(next);
    }

    private void audit(String action, DataSourceEntity source, String user) {
        LOG.info("datasource " + action + " project=" + source.getProjectCode()
                + " id=" + source.getId() + " version=" + source.getVersion() + " actor=" + user);
    }

    private void validate(DataSourceEntity entity, boolean probe) {
        String name = entity.getName();
        if (name == null || name.trim().isEmpty() || !name.equals(name.trim()) || name.length() > 128) {
            throw new IllegalArgumentException("数据源名称须为 1 至 128 个字符且首尾无空格");
        }
        if (entity.getComment() != null && entity.getComment().length() > 1024) {
            throw new IllegalArgumentException("数据源描述不能超过 1024 个字符");
        }
        try (PluginClassLoader loader = PluginClassLoader.open(pluginRoot, entity.getProvider())) {
            PluginClassLoader.call(loader, () -> {
                try (BaseDataSource plugin = DataSourceLoader.loadRuntime(entity)) {
                    Map<String, String> config = plugin.validateForCreate(entity.getProperties());
                    if (probe && plugin.verifyOnCreate(config)) {
                        plugin.doTestConnection(config);
                    }
                    return null;
                }
            });
        }
    }

    /** 回调应在返回前完成读取，不可将运行时对象或连接带出回调。 */
    public <C, R> R withOperations(DataSourceEntity entity, Class<C> capability, Function<C, R> callback) {
        Objects.requireNonNull(capability, "capability");
        Objects.requireNonNull(callback, "callback");
        Entry entry = acquire(entity);
        try {
            return entry.use(capability, callback);
        } finally {
            release(entry);
        }
    }

    private Entry acquire(DataSourceEntity entity) {
        Key key = new Key(Objects.requireNonNull(entity.getProjectCode(), "projectCode"),
                Objects.requireNonNull(entity.getId(), "dataSourceId"));
        if (!entity.isEnabled()) {
            throw new IllegalStateException("数据源已停用");
        }
        Entry current;
        Entry unused = null;
        synchronized (this) {
            if (closed) {
                throw new IllegalStateException("数据源管理器已关闭");
            }
            current = entries.get(key);
            if (current != null && current.entity.getVersion() > entity.getVersion()) {
                throw new ConcurrentModificationException("数据源版本已过期");
            }
            if (current == null || !current.matches(entity)) {
                unused = retire(current);
                current = new Entry(entity, pluginRoot);
                entries.put(key, current);
            }
            current.borrowers++;
        }
        closeUnused(unused);
        return current;
    }

    private void release(Entry entry) {
        synchronized (this) {
            if (--entry.borrowers != 0 || !entry.retired) {
                return;
            }
        }
        closeUnused(entry);
    }

    public void invalidate(long projectCode, long dataSourceId) {
        Entry unused;
        synchronized (this) {
            unused = retire(entries.remove(new Key(projectCode, dataSourceId)));
        }
        closeUnused(unused);
    }

    @Override
    public void close() {
        List<Entry> unused = new ArrayList<>();
        synchronized (this) {
            closed = true;
            for (Entry entry : entries.values()) {
                if (retire(entry) != null) {
                    unused.add(entry);
                }
            }
            entries.clear();
        }
        unused.forEach(DataSourceManager::closeUnused);
    }

    // 调用方持有管理器锁，只有最后一个使用者负责关闭。
    private static Entry retire(Entry entry) {
        if (entry == null) {
            return null;
        }
        entry.retired = true;
        return entry.borrowers == 0 ? entry : null;
    }

    private static void closeUnused(Entry entry) {
        if (entry != null) {
            try {
                try (PluginClassLoader loader = entry.loader) {
                    if (entry.source != null) {
                        PluginClassLoader.call(loader, () -> {
                            entry.source.close();
                            return null;
                        });
                    }
                }
            } catch (RuntimeException e) {
                LOG.warning("释放数据源失败，projectCode=" + entry.entity.getProjectCode()
                        + ", id=" + entry.entity.getId() + ", error=" + e.getClass().getName());
            }
        }
    }

    @Value
    private static class Key {
        long projectCode;
        long dataSourceId;
    }

    private static final class Entry {

        private final DataSourceEntity entity;
        private BaseDataSource source;
        private int borrowers;
        private boolean retired;

        private final Path root;
        private PluginClassLoader loader;

        private Entry(DataSourceEntity entity, Path root) {
            this.root = root;
            this.entity = entity;
        }

        private boolean matches(DataSourceEntity other) {
            return entity == other || (entity.getVersion() == other.getVersion()
                    && Objects.equals(entity.getProvider(), other.getProvider())
                    && Objects.equals(entity.getName(), other.getName())
                    && entity.getProperties().equals(other.getProperties()));
        }

        // 发现插件和创建连接池时只锁定当前数据源。
        private synchronized BaseDataSource source() {
            if (source == null) {
                if (loader == null) {
                    loader = PluginClassLoader.open(root, entity.getProvider());
                }
                source = PluginClassLoader.call(loader, () -> DataSourceLoader.loadRuntime(entity));
            }
            return source;
        }

        private <C, R> R use(Class<C> capability, Function<C, R> callback) {
            BaseDataSource plugin = source();
            return PluginClassLoader.call(loader, () -> {
                DataSourceOperations operations = plugin.ops();
                if (!capability.isInstance(operations)) {
                    throw new UnsupportedOperationException(entity.getProvider() + " 不支持 " + capability.getSimpleName());
                }
                return callback.apply(capability.cast(operations));
            });
        }
    }
}
