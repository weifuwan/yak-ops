# Modeling schema scripts

## Complete schema

The modeling module has one complete, repeatable schema script for each supported database dialect. Each script defines the same 25 logical tables with aligned table and index definitions:

- `modeling_mysql.sql`
- `modeling_postgresql.sql`
- `modeling_h2.sql`

The scripts are organized in two ordered sections:

1. **DDL** creates all modeling tables, indexes and table comments.
2. **DML** normalizes warehouse-layer enum values, initializes atomic-indicator `dw_type`, and seeds default data for projects that already exist in `t_yak_ops_project`:
   - Five conventional warehouse layers: ODS, DIM, DWS, DWD and ADS.
   - One protected system-default data domain (`default`) and its default business process per existing project.
   - Five unit-standard directories: currency, object quantity, ratio, ranking and time.
   - One time-period root, nine time-period categories, and seven common time-period assets.

All default-data statements are project-scoped and use deterministic IDs with `NOT EXISTS` checks. Re-running a complete schema script does not duplicate those defaults or overwrite an existing data domain. The default data domain is marked `flag = 1`, which protects it from deletion and locks its identifying names. The matching default business process is also marked `flag = 1`, consistent with normal data-domain creation. Data domains for projects created after startup are seeded on the next schema initialization; the warehouse layers also support their existing service-layer lazy initialization.

All 25 current modeling tables use the `t_yak_ops_` prefix and a non-null `project_code`. The MyBatis-Plus tenant interceptor supplies the project code from the authenticated Yak Ops workspace and scopes reads, updates and deletes for the explicit DAO tenant allowlist.

The 2.0.0 baseline defines `en_short_name` for DIM assets and the complete dimension-field metadata (`ordinal`, `field_scale`, `datetime_precision`, `default_value`, `field_precision`, `primary_flag` and `can_null`). New DIM records use `en_short_name`; other model types continue to use `table_name`. Schema initialization creates these definitions only for an empty database. Existing databases are validated without ALTER statements or historical data backfills and must already match the 2.0.0 baseline. Dimension version snapshots use schema version 4 and include only table metadata and ordered logical field definitions. Historical version envelopes that also contain Doris configuration remain readable by the modeling application; rollback restores the logical model only and never restores publish settings.

Doris publishing V1 explicitly selects `UNIQUE KEY` or `DUPLICATE KEY` and a publish mode (`INCREMENTAL` or `DROP_RECREATE`). The target database is resolved from the selected Doris datasource; the publish history stores `table_model`, `publish_mode`, `publish_remark`, and the logical `key_fields` snapshot alongside the generated DDL, model version, datasource target and execution result. `primary_flag` supplies the key columns only when `UNIQUE KEY` is selected; `DUPLICATE KEY` remains an explicit append-style table model. Distribution uses system-selected HASH keys and automatic buckets; custom distribution, fixed buckets and time partition configuration are not part of V1. Incremental publish creates a missing table or diffs a compatible existing physical table. It supports adding nullable ordinary columns and dropping ordinary columns after explicit confirmation; Key, partition and distribution columns are protected, while type, precision, nullability, table-model and Key changes are rejected and require `DROP_RECREATE`. Drop-and-recreate requires explicit confirmation and clears existing target data. `AGGREGATE KEY` is deferred and no aggregate-field metadata is added in V1. DDL preview and publishing reuse the same `DorisTypeMapper` and `DorisSchemaFactory` used by the Yak-OPS Flink CDC Doris connector. The logical `DIM` business-dimension asset cannot be published as a physical table. The 2.0.0 baseline contains the current logical Key metadata and publish-history columns. The three former mutable Doris configuration tables are not part of the baseline. No startup migration transfers legacy Key rows or drops old tables. The legacy `physical_config` column remains available for historical rows but is no longer written. Successful Doris publishes persist the live `SHOW CREATE TABLE` output in `physical_schema`. The physical snapshot is used to detect out-of-band schema drift, while every incremental plan is still calculated from the live Doris schema rather than trusting publish history. Tables created manually in Doris can be adopted as a physical baseline without a prior Yak-OPS publish record.

The database column for dimension-field precision is `field_precision`; the Java/API property is `fieldPrecision`. All four indicator-asset tables (modifier, atomic, derivative and composite) store warehouse classification in `dw_type`; they do not reference a concrete warehouse-layer row. Only the dimension-model table retains `dwh_id`, because a dimension table must reference its actual warehouse-layer definition.

The complete dialect scripts already include all modifier-scope indexes and the `dw_type` columns and indexes for indicator assets. The six one-time patch scripts for modifier indexes and derived-indicator migration have therefore been retired. A clean rebuild must use only the matching complete schema script; do not apply the retired patches afterward. If existing modeling data must be preserved, do not run the reset scripts—design a separate data-preserving migration instead.

## Full modeling reset and rebuild

The manual reset scripts remove the 25 current logical modeling tables and also drop obsolete Doris configuration tables when present under either their current `t_yak_ops_` names or former `t_cockpit_` names. They do not rename tables, migrate records or reconcile old and new table names.

**Destructive scope:** all modeling records for every project are deleted. Yak Ops base tables—including `t_yak_ops_project`, users, roles, permissions, workflow and datasource tables—are not dropped or modified by these reset scripts.

Available manual reset scripts:

- `modeling_drop_mysql.sql`
- `modeling_drop_postgresql.sql`
- `modeling_drop_h2.sql`

Back up the target database before resetting. For a MySQL database, set `DB_HOST`, `DB_PORT`, `DB_USER` and `DB_NAME`, then run the following from the repository root:

```bash
mysql -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p "$DB_NAME" < yak-ops-modeling/src/main/resources/sql/modeling_drop_mysql.sql
mysql -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p "$DB_NAME" < yak-ops-modeling/src/main/resources/sql/modeling_mysql.sql
```

For PostgreSQL or H2, use the matching `modeling_drop_<dialect>.sql` and `modeling_<dialect>.sql` scripts. Do not run `yak-ops-dao/src/main/resources/sql/yak-ops_mysql.sql` for a modeling-only reset: that is the full Yak Ops baseline schema and contains destructive DDL for base tables.

`YakOpsManager` executes the matching modeling baseline script only during first initialization of an empty database, after the core Yak Ops SQL has completed. The schema version row is written only after both scripts finish successfully. When the version table already exists, startup performs read-only version, table and column validation; it never re-runs either baseline script or applies a migration. The reset scripts remain manual-only and must never be wired into application startup.

After rebuilding, verify that:

1. All 25 current modeling tables exist and each has `project_code`; retired Doris config tables are absent.
2. The modifier, atomic, derivative and composite indicator tables have `dw_type` and no `dwh_id`; the dimension-model table retains `dwh_id`.
3. The modifier table has the four project-scoped indexes `idx_yak_indicator_modifier_5` through `idx_yak_indicator_modifier_8`.
4. Each existing project has the five default warehouse layers, one system-default data domain with its default business process, the five unit-standard directories, and the seeded time-period hierarchy/assets.
5. Base tables and existing project/user/role data remain unchanged.

Example MySQL checks:

```sql
SELECT COUNT(*) AS modeling_table_count
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN (
    't_yak_ops_business_type', 't_yak_ops_business_type_related_data_domain',
    't_yak_ops_dw_layer', 't_yak_ops_data_domain', 't_yak_ops_business_process',
    't_yak_ops_data_mart', 't_yak_ops_subject_domain', 't_yak_ops_dimension_table',
    't_yak_ops_dimension_table_fields', 't_yak_ops_dimension_table_publish', 't_yak_ops_standard_directory',
    't_yak_ops_model_review', 't_yak_ops_model_editor',
    't_yak_ops_field_standard', 't_yak_ops_code_standard', 't_yak_ops_code_detail',
    't_yak_ops_unit_standard', 't_yak_ops_dictionary_standard', 't_yak_ops_indicator_atom',
    't_yak_ops_indicator_derivative', 't_yak_ops_indicator_compose',
    't_yak_ops_indicator_modifier', 't_yak_ops_time_period_category',
    't_yak_ops_time_period', 't_yak_ops_version_management'
  );

SHOW COLUMNS FROM t_yak_ops_indicator_modifier LIKE 'dw_type';
SHOW COLUMNS FROM t_yak_ops_indicator_compose LIKE 'dw_type';
SHOW COLUMNS FROM t_yak_ops_indicator_atom LIKE 'dw_type';
SHOW COLUMNS FROM t_yak_ops_indicator_derivative LIKE 'dw_type';
SHOW COLUMNS FROM t_yak_ops_dimension_table LIKE 'dwh_id';
SHOW COLUMNS FROM t_yak_ops_dimension_table_fields LIKE 'ordinal';
SHOW COLUMNS FROM t_yak_ops_dimension_table_fields LIKE 'field_scale';
SHOW COLUMNS FROM t_yak_ops_dimension_table_fields LIKE 'datetime_precision';
SHOW COLUMNS FROM t_yak_ops_dimension_table_publish LIKE 'physical_config';
SHOW COLUMNS FROM t_yak_ops_dimension_table_fields LIKE 'default_value';
SHOW INDEX FROM t_yak_ops_dimension_table_publish;
SHOW INDEX FROM t_yak_ops_indicator_modifier;
SELECT project_code, COUNT(*) AS layer_count
FROM t_yak_ops_dw_layer
GROUP BY project_code;

SELECT project_code, id, en_short_name, cn_name, flag
FROM t_yak_ops_data_domain
WHERE en_short_name = 'default';
```

## Schema compatibility

Yak Ops 2.0.0 supports the MySQL, PostgreSQL and H2 baseline scripts. Quartz scheduler tables are included in each core dialect baseline; the schema initializer validates them without starting the Quartz scheduler or JDBC registry. It intentionally does not upgrade historical database schemas. A database with a missing, older or mismatched schema version is rejected before application startup; existing tables are never renamed, altered, merged or dropped by the initializer. Back up historical installations and plan any required data export/import separately before adopting the 2.0.0 baseline.

Every modeling table must contain a non-null `project_code`; the read-only schema preflight verifies that the full set of 25 modeling tables and the current dimension/indicator columns exist. When another modeling table is added, update all three dialect scripts, the DAO tenant allowlist, the schema preflight list, and all three reset scripts together.

## Indicator field references

For existing 2.0.0 databases, back up and apply the matching `upgrade_indicator_field_<dialect>.sql` once before deploying this build. These scripts add nullable reference columns and an index without deleting existing data. For new installations use only the complete baseline script. The startup schema validator remains read-only. Do not run reset scripts to upgrade.

## Model collaboration and approvals

Before upgrading an existing installation, back up the metadata database and run exactly one
of `upgrade_model_review_mysql.sql`, `upgrade_model_review_postgresql.sql` or
`upgrade_model_review_h2.sql` according to the metadata database engine. These additive scripts
create two empty tables. They preserve existing directors, reviewers, versions and physical tables.
Run the script before replacing the API and UI together. The startup preflight requires both tables.
For a new installation use the complete baseline only. Never use a reset script for an upgrade.

A legacy asset starts under the workspace owner. Free-text names do not grant access.
The owner or a system administrator can transfer it to a writable member. The first mutation
persists that ownership. Rolling back a version restores a draft and keeps the current access list.
If the application release is rolled back, leave the new tables intact and suspend writes from
old clients until review state and versions can be reconciled. Older releases lack these checks.
