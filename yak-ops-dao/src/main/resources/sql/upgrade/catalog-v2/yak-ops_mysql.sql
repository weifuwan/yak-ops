-- DataSource V2 and federated metadata
CREATE TABLE IF NOT EXISTS t_yak_ops_datasource_v2 (
    project_code BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    source_name VARCHAR(128) NOT NULL,
    provider VARCHAR(128) NOT NULL,
    description VARCHAR(1024),
    encrypted_config LONGTEXT NOT NULL,
    enabled BOOLEAN NOT NULL,
    config_version BIGINT NOT NULL,
    created_by VARCHAR(255) NOT NULL,
    created_at BIGINT NOT NULL,
    modified_by VARCHAR(255) NOT NULL,
    modified_at BIGINT NOT NULL,
    PRIMARY KEY (project_code, source_id),
    CONSTRAINT uk_yak_source_v2_name UNIQUE (project_code, source_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS t_yak_ops_meta_object (
    object_id VARCHAR(36) NOT NULL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    parent_id VARCHAR(36) NOT NULL,
    object_kind VARCHAR(16) NOT NULL,
    object_name VARCHAR(255) NOT NULL,
    snapshot_json LONGTEXT NOT NULL,
    revision BIGINT NOT NULL,
    stale BOOLEAN NOT NULL,
    modified_at BIGINT NOT NULL,
    CONSTRAINT uk_yak_meta_path UNIQUE (project_code, source_id, parent_id, object_name),
    CONSTRAINT fk_yak_meta_source FOREIGN KEY (project_code, source_id)
        REFERENCES t_yak_ops_datasource_v2 (project_code, source_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS t_yak_ops_catalog_audit (
    event_id VARCHAR(36) NOT NULL PRIMARY KEY,
    project_code BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    action_name VARCHAR(48) NOT NULL,
    actor VARCHAR(255) NOT NULL,
    object_path VARCHAR(2048),
    created_at BIGINT NOT NULL,
    KEY idx_yak_catalog_audit (project_code, source_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
