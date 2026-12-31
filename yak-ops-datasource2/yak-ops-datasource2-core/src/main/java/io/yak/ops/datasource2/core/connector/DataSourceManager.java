package io.yak.ops.datasource2.core.connector;

import io.yak.ops.datasource2.core.meta.DataSourceEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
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

    /** 回调应在返回前完成读取，不可将运行时对象或连接带出回调。 */
    public <C, R> R withOperations(DataSourceEntity entity, Class<C> capability, Function<C, R> callback) {
        Objects.requireNonNull(capability, "capability");
        Objects.requireNonNull(callback, "callback");
        Entry entry = acquire(entity);
        try {
            DataSourceOperations operations = entry.operations();
            if (!capability.isInstance(operations)) {
                throw new UnsupportedOperationException(
                        entity.getProvider() + " 不支持 " + capability.getSimpleName());
            }
            return callback.apply(capability.cast(operations));
        } finally {
            release(entry);
        }
    }

    private Entry acquire(DataSourceEntity entity) {
        Key key = new Key(Objects.requireNonNull(entity.getProjectCode(), "projectCode"),
                Objects.requireNonNull(entity.getId(), "dataSourceId"));
        Entry current;
        Entry unused = null;
        synchronized (this) {
            if (closed) {
                throw new IllegalStateException("数据源管理器已关闭");
            }
            current = entries.get(key);
            if (current == null || !current.matches(entity)) {
                unused = retire(current);
                current = new Entry(entity);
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
        if (entry != null && entry.source != null) {
            try {
                entry.source.close();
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

        private Entry(DataSourceEntity entity) {
            this.entity = entity;
        }

        private boolean matches(DataSourceEntity other) {
            return entity == other || (Objects.equals(entity.getProvider(), other.getProvider())
                    && Objects.equals(entity.getName(), other.getName())
                    && entity.getProperties().equals(other.getProperties()));
        }

        // 发现插件和创建连接池时只锁定当前数据源。
        private synchronized DataSourceOperations operations() {
            if (source == null) {
                source = DataSourceLoader.loadRuntime(entity);
            }
            return source.ops();
        }
    }
}
