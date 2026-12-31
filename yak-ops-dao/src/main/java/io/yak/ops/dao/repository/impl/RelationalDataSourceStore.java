package io.yak.ops.dao.repository.impl;

import io.yak.ops.datasource2.core.meta.AuditInfo;
import io.yak.ops.datasource2.core.meta.DataSourceEntity;
import io.yak.ops.datasource2.core.meta.DataSourceInfo;
import io.yak.ops.datasource2.core.store.DataSourceStore;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public final class RelationalDataSourceStore implements DataSourceStore {

    private static final String SOURCE = "t_yak_ops_datasource_v2";
    private static final String WHERE = " WHERE project_code=? AND source_id=?";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final CatalogConfigCodec codec;

    public RelationalDataSourceStore(JdbcTemplate jdbc, TransactionTemplate transactions, String key) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.codec = new CatalogConfigCodec(key);
    }

    @Override
    public List<DataSourceInfo> list(long projectCode, long offset, int limit) {
        return jdbc.query("SELECT source_id,source_name,provider,description,enabled,config_version,"
                + "created_by,created_at,modified_by,modified_at FROM " + SOURCE
                + " WHERE project_code=? ORDER BY source_id LIMIT ? OFFSET ?",
                (row, i) -> new DataSourceInfo(row.getLong("source_id"), projectCode, row.getString("source_name"),
                        row.getString("provider"), row.getString("description"), row.getBoolean("enabled"),
                        row.getLong("config_version"), auditInfo(row)), projectCode, limit, offset);
    }

    private AuditInfo auditInfo(ResultSet row) throws SQLException {
        return new AuditInfo(row.getString("created_by"), Instant.ofEpochMilli(row.getLong("created_at")),
                row.getString("modified_by"), Instant.ofEpochMilli(row.getLong("modified_at")));
    }

    @Override
    public DataSourceEntity get(long projectCode, long id) {
        List<DataSourceEntity> results = jdbc.query("SELECT * FROM " + SOURCE + WHERE, (row, index) -> {
            long version = row.getLong("config_version");
            String provider = row.getString("provider");
            return DataSourceEntity.builder().id(id).projectCode(projectCode)
                    .provider(provider).name(row.getString("source_name")).comment(row.getString("description"))
                    .properties(codec.decode(projectCode, id, provider, version, row.getString("encrypted_config")))
                    .version(version).enabled(row.getBoolean("enabled"))
                    .auditInfo(auditInfo(row)).build();
        }, projectCode, id);
        if (results.isEmpty()) {
            throw new NoSuchElementException("项目内未找到该数据源");
        }
        return results.get(0);
    }

    @Override
    public void insert(DataSourceEntity entity) {
        AuditInfo audit = entity.getAuditInfo();
        String config = encode(entity);
        transactions.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO " + SOURCE
                    + " (project_code,source_id,source_name,provider,description,encrypted_config,enabled,config_version,"
                    + "created_by,created_at,modified_by,modified_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    entity.getProjectCode(), entity.getId(), entity.getName(), entity.getProvider(), entity.getComment(),
                    config, entity.isEnabled(), entity.getVersion(), audit.getCreator(), audit.getCreateTime().toEpochMilli(),
                    audit.getLastModifier(), audit.getLastModifiedTime().toEpochMilli());
            CatalogAudit.record(jdbc, entity.getProjectCode(), entity.getId(), "CREATE_SOURCE",
                    audit.getCreator(), entity.getName());
        });
    }

    @Override
    public void update(DataSourceEntity entity, long expectedVersion) {
        AuditInfo audit = entity.getAuditInfo();
        String config = encode(entity);
        transactions.executeWithoutResult(status -> {
            DataSourceEntity old = get(entity.getProjectCode(), entity.getId());
            check(jdbc.update("UPDATE " + SOURCE + " SET source_name=?,description=?,encrypted_config=?,enabled=?,"
                    + "config_version=?,modified_by=?,modified_at=?" + WHERE + " AND config_version=? AND provider=?",
                    entity.getName(), entity.getComment(), config, entity.isEnabled(), entity.getVersion(),
                    audit.getLastModifier(), audit.getLastModifiedTime().toEpochMilli(), entity.getProjectCode(),
                    entity.getId(), expectedVersion, entity.getProvider()));
            if (!java.util.Objects.equals(old.getProperties().get("jdbc-url"), entity.getProperties().get("jdbc-url"))
                    || !java.util.Objects.equals(old.getProperties().get("jdbc-database"), entity.getProperties().get("jdbc-database"))) {
                jdbc.update("DELETE FROM t_yak_ops_meta_object" + WHERE, entity.getProjectCode(), entity.getId());
            } else if (!old.getProperties().equals(entity.getProperties())) {
                jdbc.update("UPDATE t_yak_ops_meta_object SET stale=?" + WHERE, true, entity.getProjectCode(), entity.getId());
            }
            String action = old.isEnabled() == entity.isEnabled() ? "UPDATE_SOURCE"
                    : entity.isEnabled() ? "ENABLE_SOURCE" : "DISABLE_SOURCE";
            CatalogAudit.record(jdbc, entity.getProjectCode(), entity.getId(), action,
                    audit.getLastModifier(), entity.getName());
        });
    }

    @Override
    public void delete(long projectCode, long id, long version, String actor) {
        transactions.executeWithoutResult(status -> {
            check(jdbc.update("DELETE FROM " + SOURCE + WHERE + " AND config_version=?", projectCode, id, version));
            CatalogAudit.record(jdbc, projectCode, id, "DROP_SOURCE", actor, null);
        });
    }

    private String encode(DataSourceEntity entity) {
        return codec.encode(entity.getProjectCode(), entity.getId(), entity.getProvider(),
                entity.getVersion(), entity.getProperties());
    }

    private void check(int count) {
        if (count != 1) {
            throw new ConcurrentModificationException("数据源已变更或删除");
        }
    }
}
