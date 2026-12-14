-- Apply once to an existing 2.0.0 database before starting the new application. Back up first.
ALTER TABLE t_yak_ops_dimension_table_fields ADD COLUMN indicator_id varchar(32) NULL;
ALTER TABLE t_yak_ops_dimension_table_fields ADD COLUMN indicator_type varchar(32) NULL;
ALTER TABLE t_yak_ops_dimension_table_fields ADD COLUMN indicator_version integer NULL;
CREATE INDEX idx_yak_dimension_fields_indicator ON t_yak_ops_dimension_table_fields (project_code, indicator_type, indicator_id);
