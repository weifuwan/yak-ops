package io.yak.ops.dao.repository.impl;

import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.Schema;
import io.yak.ops.meta.api.rel.Column;
import io.yak.ops.meta.api.rel.Table;
import io.yak.ops.meta.api.store.CatalogVersion;
import io.yak.ops.meta.api.store.MetadataObject;
import io.yak.ops.meta.api.store.MetadataStore;

import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 平台对象只在读取详情时导入。按数据源行加锁，锁内不访问外部系统。 */
public final class RelationalMetadataStore implements MetadataStore {

    private static final String ROOT = "-";
    private static final String OBJECT = "t_yak_ops_meta_object";
    private static final String PATH = " WHERE project_code=? AND source_id=? AND parent_id=?";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final RowMapper<MetadataObject> MAPPER = (row, index) ->
            new MetadataObject(row.getString("object_id"), row.getString("parent_id"), row.getString("object_kind"),
                    row.getString("object_name"), row.getString("snapshot_json"), row.getLong("revision"),
                    row.getBoolean("stale"), row.getLong("modified_at"));

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public RelationalMetadataStore(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    @Override
    public void importSchema(CatalogVersion source, Schema schema) {
        String name = schema.getIdentifier().getName();
        String snapshot = json(schema);
        mutate(source, () -> save(source, ROOT, "SCHEMA", name, snapshot, child(source, ROOT, name)));
    }

    @Override
    public void importTable(CatalogVersion source, Table table) {
        String schema = table.getIdentifier().getNamespace().last();
        String name = table.getIdentifier().getName();
        String snapshot = json(table);
        mutate(source, () -> {
            MetadataObject database = child(source, ROOT, schema);
            if (database == null || database.isStale()) {
                throw new ConcurrentModificationException("数据库已变更，请重新加载表结构");
            }
            String schemaId = database.getId();
            String tableId = save(source, schemaId, "TABLE", name, snapshot, child(source, schemaId, name));
            Map<String, MetadataObject> existing = new HashMap<>();
            for (MetadataObject item : children(source, tableId)) {
                existing.put(item.getName(), item);
            }
            for (Column column : table.getColumns()) {
                String field = column.getName();
                save(source, tableId, "COLUMN", field, json(column), existing.remove(field));
            }
            for (MetadataObject dropped : existing.values()) {
                jdbc.update("DELETE FROM " + OBJECT + " WHERE object_id=?", dropped.getId());
            }
        });
    }

    @Override
    public Optional<MetadataObject> find(CatalogVersion source, String schema, String table, String column) {
        MetadataObject item = child(source, ROOT, schema);
        if (item != null && table != null) {
            item = child(source, item.getId(), table);
        }
        if (item != null && column != null) {
            if (table == null) {
                throw new IllegalArgumentException("查询字段必须指定表名");
            }
            item = child(source, item.getId(), column);
        }
        return Optional.ofNullable(item);
    }

    @Override
    public void recordChange(CatalogVersion source, Capability action, String schema, String table,
                             String target, String actor) {
        mutate(source, () -> {
            CatalogAudit.record(jdbc, source.getProjectCode(), source.getDataSourceId(), action.name(),
                    actor, json(Arrays.asList(schema, table, target)));
            MetadataObject database = child(source, ROOT, schema);
            if (database == null) {
                return;
            }
            if (action == Capability.DROP_SCHEMA || action == Capability.CREATE_SCHEMA) {
                remove(source, database);
                return;
            }
            MetadataObject current = child(source, database.getId(), table);
            if (action == Capability.RENAME_TABLE) {
                MetadataObject previous = child(source, database.getId(), target);
                if (previous != null && !previous.getId().equals(current == null ? null : current.getId())) {
                    remove(source, previous);
                }
            }
            if (current == null) {
                return;
            }
            if (action == Capability.DROP_TABLE || action == Capability.CREATE_TABLE) {
                remove(source, current);
                return;
            }
            if (action == Capability.DROP_COLUMN || action == Capability.ADD_COLUMN) {
                MetadataObject replaced = child(source, current.getId(), target);
                if (replaced != null) {
                    remove(source, replaced);
                }
            }
            if (action == Capability.RENAME_TABLE) {
                jdbc.update("UPDATE " + OBJECT + " SET object_name=?,revision=revision+1 WHERE object_id=?",
                        target, current.getId());
            }
            jdbc.update("UPDATE " + OBJECT + " SET stale=?,modified_at=? WHERE object_id=? OR parent_id=?",
                    true, System.currentTimeMillis(), current.getId(), current.getId());
        });
    }

    private void mutate(CatalogVersion source, Runnable work) {
        transactions.executeWithoutResult(status -> {
            List<Long> versions = jdbc.query("SELECT config_version FROM t_yak_ops_datasource_v2 "
                    + "WHERE project_code=? AND source_id=? AND enabled=? FOR UPDATE",
                    (row, i) -> row.getLong(1), source.getProjectCode(), source.getDataSourceId(), true);
            if (versions.isEmpty() || versions.get(0) != source.getVersion()) {
                throw new ConcurrentModificationException("数据源已变更，不能保存本次元数据");
            }
            work.run();
        });
    }

    private MetadataObject child(CatalogVersion source, String parent, String name) {
        List<MetadataObject> items = jdbc.query("SELECT * FROM " + OBJECT + PATH + " AND object_name=?", MAPPER,
                source.getProjectCode(), source.getDataSourceId(), parent, name);
        return items.isEmpty() ? null : items.get(0);
    }

    private List<MetadataObject> children(CatalogVersion source, String parent) {
        return jdbc.query("SELECT * FROM " + OBJECT + PATH, MAPPER, source.getProjectCode(), source.getDataSourceId(), parent);
    }

    private String save(CatalogVersion source, String parent, String kind, String name,
                        String snapshot, MetadataObject old) {
        long now = System.currentTimeMillis();
        if (old == null) {
            String id = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO " + OBJECT + " (object_id,project_code,source_id,parent_id,object_kind,"
                    + "object_name,snapshot_json,revision,stale,modified_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    id, source.getProjectCode(), source.getDataSourceId(), parent, kind, name, snapshot, 1L, false, now);
            return id;
        }
        boolean changed = !old.getSnapshot().equals(snapshot);
        if (old.isStale() || changed) {
            jdbc.update("UPDATE " + OBJECT + " SET snapshot_json=?,revision=?,stale=?,modified_at=? WHERE object_id=?",
                    snapshot, old.getRevision() + (changed ? 1 : 0), false, now, old.getId());
        }
        return old.getId();
    }

    private void remove(CatalogVersion source, MetadataObject item) {
        if ("SCHEMA".equals(item.getKind())) {
            for (MetadataObject table : children(source, item.getId())) {
                remove(source, table);
            }
        }
        jdbc.update("DELETE FROM " + OBJECT + " WHERE object_id=? OR parent_id=?", item.getId(), item.getId());
    }

    private static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法序列化元数据", e);
        }
    }
}
