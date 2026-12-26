-- Ownership and the current review. Immutable approved snapshots remain in version_management.
CREATE TABLE IF NOT EXISTS t_yak_ops_model_review (
    id varchar(32) NOT NULL PRIMARY KEY,
    project_code bigint NOT NULL,
    asset_type varchar(32) NOT NULL,
    asset_id varchar(32) NOT NULL,
    owner_id integer NOT NULL,
    review_state varchar(16) NOT NULL,
    revision varchar(32) NOT NULL,
    requester_id integer,
    reviewer_id integer,
    review_note varchar(1000),
    target_source integer,
    target_database varchar(255),
    target_model varchar(32),
    target_replicas integer,
    approved_version integer,
    asset_name varchar(512),
    create_time timestamp NULL,
    create_by varchar(100),
    update_time timestamp NULL,
    update_by varchar(100),
    CONSTRAINT uk_yak_review_asset UNIQUE (project_code, asset_type, asset_id)
);

CREATE TABLE IF NOT EXISTS t_yak_ops_model_editor (
    id varchar(32) NOT NULL PRIMARY KEY,
    project_code bigint NOT NULL,
    review_id varchar(32) NOT NULL,
    user_id integer NOT NULL,
    membership_id integer NOT NULL,
    create_time timestamp NULL,
    create_by varchar(100),
    update_time timestamp NULL,
    update_by varchar(100),
    CONSTRAINT uk_yak_review_editor UNIQUE (project_code, review_id, user_id)
);
