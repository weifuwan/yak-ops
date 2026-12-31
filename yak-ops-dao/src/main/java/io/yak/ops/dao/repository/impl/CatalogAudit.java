package io.yak.ops.dao.repository.impl;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

final class CatalogAudit {

    private CatalogAudit() {
    }

    static void record(JdbcTemplate jdbc, long project, long source, String action, String actor, String path) {
        jdbc.update("INSERT INTO t_yak_ops_catalog_audit "
                + "(event_id,project_code,source_id,action_name,actor,object_path,created_at) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID().toString(), project, source, action, actor, path, System.currentTimeMillis());
    }
}
