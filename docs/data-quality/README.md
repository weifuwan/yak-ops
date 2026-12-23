# Data Quality Management and Validation Workflows

Status: Superseded by [v1-redesign.md](./v1-redesign.md), with follow-up iterations in [v2-plan.md](./v2-plan.md). The content below is retained as the earlier design history.

This document describes the design and implementation plan for the Data Quality roadmap item:

> Explore more complete data quality management and validation workflows.
> Connect quality checks more closely with data development and operations.

The design targets the current `main` architecture (`yak-ops-api`, `yak-ops-service`, `yak-ops-dao`,
`yak-ops-task-plugin`, `yak-ops-worker`, `yak-ops-master`, and `yak-ops-ui/apps/web`). It preserves the
useful product behavior implemented in `v0.1.0` (`yak-ops-business-quality`) without reintroducing the
removed `yak-ops-business-*` framework or its in-process quality worker.

---

## 1. Goals and Constraints

### 1.1 Goals

- Publish a complete quality lifecycle: rule/template management, monitor configuration, manual and
  scheduled execution, rule-level evidence, and operational visibility.
- Restrict quality targets to **dimension-modeling published tables** and their modeling metadata.
- Execute quality checks on **Worker** as aggregate SQL tasks, not in the API process.
- Make quality checks first-class **Data Development** task nodes and **Operations** objects:
  workflow instances, task instances, logs, schedules, and alerts.
- Follow root `AGENTS.md` (backend) and `yak-ops-ui/FRONTEND_RULES.md` (frontend).

### 1.2 Non-goals

- No separate scheduler, alert delivery system, task catalog, or project framework.
- No independent quality table-asset registry sourced from arbitrary datasource catalogs.
- No direct database access from the Worker to platform tables.
- No compatibility layer for removed `yak-ops-business-*` modules or `yak_quality_*` table names.

---

## 2. Existing References in `main`

The implementation reuses the following existing patterns instead of inventing new ones:

| Concern | Existing reference |
| --- | --- |
| Hidden task + single-node workflow lifecycle | `DataSyncDefinitionServiceImpl` (`createWorkflowDefinition`, versioned update, publish/unpublish, active-instance checks) |
| Workflow online/edit/delete rules | `WorkflowDefinitionServiceImpl` (`updateWorkflowDefinition` rejects `ONLINE`; `deleteWorkflowDefinitionByCode` requires offline schedule and active-instance checks) |
| Workflow scheduling | `SchedulerService` / `SchedulerServiceImpl` (`ScheduleParam`, Quartz cron via `CronUtils`, online/offline projection) |
| Workflow alerts | `WorkflowManualTrigger` / `WorkflowScheduleTrigger`, `WorkflowAlertManager` (`WarningType` + `warningGroupId`) |
| Task datasource authorization | `TaskDatasourcePermissionChecker` (uses `AbstractParameters.getResources()`) |
| Datasource injection into Worker tasks | `TaskExecutionContextFactory` (injects `DataSourceParameters` for `ResourceType.DATASOURCE`) |
| Worker JDBC execution | `SqlTask` / `DataSourceClientProvider.getAdHocConnection` |
| Worker → Master rich result reporting | `DataSync` RPC report: `RpcReportPublisher`, `IDataSyncReportListener`, `DataSyncReportListenerImpl`, `DataSyncExecutionReportService` |
| Modeling metadata and project isolation | `t_yak_ops_dimension_table`, `t_yak_ops_dimension_table_fields`, `t_yak_ops_dimension_table_publish`; `ProjectCodeContext` + `ModelingProjectAccessInterceptor` |
| Frontend boundaries | `app/<domain>` → `service/<domain>` → `service/http`; Yak UI; TanStack Query; URL-owned filters/pagination |

---

## 3. Architecture

```text
Quality UI (quality pages, Data Development node editor, Operations links)
        │
        ▼
yak-ops-api: DataQuality*Controller -> DataQuality*Service
        │
        ├── Modeling published-table metadata (project-scoped reads)
        ├── TaskDefinition + WorkflowDefinition lifecycle (hidden monitor workflow)
        ├── Schedule lifecycle (existing SchedulerService)
        └── Execution admission / query (quality execution tables)
        │
        ▼ (trigger workflow)
yak-ops-master: WorkflowInstance / TaskInstance / Dispatch
        │
        ▼
yak-ops-worker: DATA_QUALITY task plugin (yak-ops-task-data-quality)
        ├── DataQualitySqlCompiler / DataQualityMetricEvaluator
        ├── JDBC aggregate SQL through datasource plugin
        └── RPC reports (START / FINAL)
        │
        ▼
yak-ops-master: DataQualityReportListenerImpl
        │
        ▼
yak-ops-service: DataQualityExecutionReportService
        ├── quality_execution / quality_rule_execution
        └── monitor last-result projection
```

Data Development can also place a `DATA_QUALITY` node directly in a user workflow. That node embeds a
frozen monitor snapshot in its task parameters and reuses the same Worker plugin and report pipeline.
Schedule/alert behavior is then owned by the containing workflow, exactly like any other task node.

---

## 4. Data Model

All quality tables use the `t_yak_ops_` prefix and are maintained in MySQL, PostgreSQL, and H2 SQL
files under `yak-ops-dao/src/main/resources/sql/`. The existing modeling tables are not modified.

Quality tables are intentionally **not** added to `DaoConfiguration.MODELING_TENANT_TABLES`:
background Worker/Master paths have no HTTP project context. Quality DAO/service methods always filter
by `project_code` explicitly and pass `projectCode` through background report payloads.

### 4.1 `t_yak_ops_quality_rule_template`

Project-scoped custom rule templates. Built-in templates are code-defined read-only catalog entries
(returned together with custom templates by the template API) to avoid duplicating seed DML across three
SQL dialects.

- `id` BIGINT PK AUTO
- `project_code` BIGINT NOT NULL
- `template_code` VARCHAR(64) NOT NULL
- `template_name` VARCHAR(100) NOT NULL
- `description` VARCHAR(500)
- `rule_type` VARCHAR(40) NOT NULL
- `rule_scope` VARCHAR(20) NOT NULL
- `quality_dimension` VARCHAR(40) NOT NULL
- `parameter_schema_json` TEXT NOT NULL
- `builtin` TINYINT(1) NOT NULL DEFAULT 0
- `enabled` TINYINT(1) NOT NULL DEFAULT 1
- `sort_order` INT NOT NULL DEFAULT 0
- `folder_id` BIGINT
- `template_sql` MEDIUMTEXT
- `set_flag` VARCHAR(1000)
- `check_type` VARCHAR(32)
- `check_method` VARCHAR(64)
- `created_by` VARCHAR(128)
- `create_time` / `update_time` DATETIME(3)
- Indexes: UNIQUE `(project_code, template_code)`

### 4.2 `t_yak_ops_quality_template_folder`

- `id`, `project_code`, `parent_id`, `folder_name`, `sort_order`, `created_by`, `create_time`,
  `update_time`
- UNIQUE `(project_code, parent_id, folder_name)` (or equivalent with root handling)

### 4.3 `t_yak_ops_quality_monitor`

- `id` BIGINT PK AUTO
- `project_code` BIGINT NOT NULL
- `monitor_name` VARCHAR(100) NOT NULL
- `description` VARCHAR(500)
- `dimension_table_id` VARCHAR(32) NOT NULL — modeling table ID
- `publish_id` VARCHAR(32) NOT NULL — modeling publish record used for the target snapshot
- `datasource_id` INT NOT NULL
- `datasource_name` VARCHAR(128)
- `database_name` VARCHAR(128)
- `table_name` VARCHAR(256) NOT NULL
- `table_cn_name` VARCHAR(255)
- `where_clause` TEXT
- `owner` VARCHAR(100) NOT NULL
- `enabled` TINYINT(1) NOT NULL DEFAULT 0 — mirrors hidden workflow release state
- `task_code` BIGINT NOT NULL
- `workflow_definition_code` BIGINT NOT NULL
- `revision` INT NOT NULL DEFAULT 1 — optimistic concurrency
- `last_result` VARCHAR(20) NOT NULL DEFAULT 'NOT_RUN'
- `last_execution_no` VARCHAR(64)
- `last_run_time` DATETIME(3)
- `create_time` / `update_time` / `created_by` / `updated_by`
- Indexes: UNIQUE `(project_code, monitor_name)`, UNIQUE `(project_code, task_code)`,
  `(project_code, dimension_table_id)`, `(project_code, enabled, last_result)`

### 4.4 `t_yak_ops_quality_monitor_rule`

- `id` BIGINT PK AUTO
- `monitor_id` BIGINT NOT NULL
- `template_id` BIGINT
- `template_code` VARCHAR(64) NOT NULL
- `rule_name` VARCHAR(100) NOT NULL
- `rule_type` VARCHAR(40) NOT NULL
- `rule_scope` VARCHAR(20) NOT NULL
- `quality_dimension` VARCHAR(40) NOT NULL
- `column_name` VARCHAR(256)
- `comparison_operator` VARCHAR(20) NOT NULL
- `threshold_value` DECIMAL(30,10)
- `threshold_end` DECIMAL(30,10)
- `enum_values_json` TEXT
- `custom_sql` MEDIUMTEXT
- `enabled` TINYINT(1) NOT NULL DEFAULT 1
- `sort_order` INT NOT NULL DEFAULT 0
- `create_time` / `update_time`
- Indexes: `(monitor_id, sort_order)`, `(monitor_id, enabled)`

### 4.5 `t_yak_ops_quality_monitor_setting`

- `monitor_id` BIGINT PK
- `run_mode` VARCHAR(20) NOT NULL DEFAULT 'MANUAL' — `MANUAL` / `SCHEDULE`
- `cron_expression` VARCHAR(128) — Quartz cron, validated by existing `CronUtils`
- `schedule_start_time` / `schedule_end_time` DATETIME(3) — optional UI schedule bounds; defaults filled
  when creating the schedule
- `schedule_timezone` VARCHAR(64)
- `rule_failure_action` VARCHAR(20) NOT NULL DEFAULT 'CONTINUE' — `CONTINUE` / `STOP`
- `warning_type` VARCHAR(20) NOT NULL DEFAULT 'NONE' — existing `WarningType`
- `warning_group_id` INT
- `worker_group` VARCHAR(255) NOT NULL DEFAULT 'default'
- `tenant_code` VARCHAR(255) NOT NULL DEFAULT 'default'
- `create_time` / `update_time`

No `next_run_time` projection is stored here; the existing `Schedule`/Quartz projection owns runtime next
fire state, avoiding a second source of truth.

### 4.6 `t_yak_ops_quality_execution`

- `id` BIGINT PK AUTO
- `project_code` BIGINT NOT NULL
- `execution_no` VARCHAR(64) NOT NULL
- `monitor_id` BIGINT NOT NULL
- `monitor_name` VARCHAR(100) NOT NULL
- `dimension_table_id` VARCHAR(32)
- `publish_id` VARCHAR(32)
- `datasource_id` INT NOT NULL
- `datasource_name` VARCHAR(128)
- `database_name` VARCHAR(128)
- `table_name` VARCHAR(256) NOT NULL
- `trigger_type` VARCHAR(20) NOT NULL — `MANUAL` / `SCHEDULE` / `WORKFLOW`
- `task_instance_id` INT
- `workflow_instance_id` INT
- `execution_status` VARCHAR(20) NOT NULL DEFAULT 'WAITING'
  — `WAITING` / `RUNNING` / `SUCCESS` / `FAILED` / `CANCELED`
- `check_result` VARCHAR(20) NOT NULL DEFAULT 'RUNNING'
  — `PASSED` / `NOT_PASSED` / `ERROR` / `RUNNING`
- `total_rules` / `passed_rules` / `failed_rules` / `error_rules` / `not_run_rules` INT NOT NULL DEFAULT 0
- `operator_name` VARCHAR(128) NOT NULL
- `queued_at` DATETIME(3) NOT NULL
- `started_at` / `finished_at` DATETIME(3)
- `duration_ms` BIGINT
- `error_message` VARCHAR(1000)
- `create_time` / `update_time`
- Indexes: UNIQUE `(project_code, execution_no)`,
  `(project_code, monitor_id, queued_at)`,
  `(project_code, execution_status, queued_at)`,
  `(project_code, check_result, queued_at)`,
  `(project_code, task_instance_id)`,
  `(project_code, workflow_instance_id)`

### 4.7 `t_yak_ops_quality_rule_execution`

- `id` BIGINT PK AUTO
- `execution_id` BIGINT NOT NULL
- `rule_id` BIGINT
- `rule_name` VARCHAR(100) NOT NULL
- `template_code` VARCHAR(64)
- `rule_type` VARCHAR(40)
- `column_name` VARCHAR(256)
- `check_result` VARCHAR(20) NOT NULL — `PASSED` / `NOT_PASSED` / `ERROR` / `NOT_RUN`
- `metric_value` VARCHAR(256)
- `expected_value` VARCHAR(500)
- `executed_sql` MEDIUMTEXT
- `error_message` VARCHAR(1000)
- `duration_ms` BIGINT
- `create_time` DATETIME(3)
- Indexes: `(execution_id, id)`, `(rule_id, create_time)`

### 4.8 Shared enums

Add shared enums in `yak-ops-common` (for example `io.yak.ops.common.enums`) rather than reusing the
DolphinScheduler legacy `io.yak.ops.plugin.task.api.enums.dp` enums:

- `DataQualityRuleType`: `TABLE_ROW_COUNT`, `COLUMN_NOT_NULL`, `COLUMN_UNIQUE`, `COLUMN_RANGE`,
  `COLUMN_ENUM`, `CUSTOM_SQL`
- `DataQualityComparisonOperator`: `GT`, `GTE`, `EQ`, `LTE`, `LT`, `BETWEEN`
- `DataQualityCheckResult`: `PASSED`, `NOT_PASSED`, `ERROR`, `RUNNING`, `NOT_RUN`
- `DataQualityExecutionStatus`: `WAITING`, `RUNNING`, `SUCCESS`, `FAILED`, `CANCELED`
- `DataQualityTriggerType`: `MANUAL`, `SCHEDULE`, `WORKFLOW`
- `DataQualityRuleFailureAction`: `CONTINUE`, `STOP`

Persisted values use explicit string codes via `@EnumValue`, never ordinals.

---

## 5. Published Dimension-Table Metadata Source

A quality target is valid only when all of the following hold within the current project:

1. `t_yak_ops_dimension_table` contains the table and it is submitted.
2. `t_yak_ops_dimension_table_publish` has at least one record for that table with
   `status = SUCCESS`.
3. The **latest successful publish record** (`ORDER BY create_time DESC, id DESC`) determines the
   physical target:
   - `publish_id`
   - `datasource_id`, `datasource_name`
   - `target_database`, `target_table`
4. Field metadata comes from `t_yak_ops_dimension_table_fields` (field name, Chinese name, data type,
   primary flag, nullability, remark). Column rules must reference an existing modeling field.

The monitor stores the target snapshot (`dimension_table_id`, `publish_id`, datasource/database/table)
and the frozen `DATA_QUALITY` task parameters store the target and rule snapshot. Re-publishing or
editing the modeling table later does not silently mutate existing monitors or versioned workflow tasks;
the quality UI compares the stored `publish_id` with the latest successful publish record and indicates
when a monitor snapshot is stale.

### 5.1 Project-context requirement

Modeling tables are protected by the MyBatis `TenantLineInnerInterceptor`, which requires
`ProjectCodeContext`. `AppConfiguration` currently registers `ModelingProjectAccessInterceptor` only for
`/projects/*/modeling/**`. Add an equivalent registration for `/projects/*/data-quality/**` that:

- validates project read/write permission (read for `GET`, write for mutating methods),
- sets `ProjectCodeContext` before controller/service execution,
- clears it in `afterCompletion`.

All quality read endpoints use `GET` with query parameters so they are classified as read operations.
Quality tables themselves are queried with explicit `project_code` filters in DAO/service code.

### 5.2 Published table query

The candidate table list is a paginated query joining the modeling table, its latest successful publish
record, and a field count/summary. It must use MyBatis-Plus `Page`/`IPage` (no in-memory pagination).
The SQL must be verified against MySQL, PostgreSQL, and H2. If the tenant interceptor does not rewrite a
custom joined query as expected, implement the published-table query through a dedicated DAO method
tested with `ProjectCodeContext` on H2 and adjust the query shape rather than disabling tenant isolation.

---

## 6. Worker Task Plugin: `DATA_QUALITY`

New module: `yak-ops-task-plugin/yak-ops-task-data-quality`.

### 6.1 Registration and packaging

- `DataQualityTaskChannelFactory` implements `TaskChannelFactory` with `@AutoService`, name
  `DATA_QUALITY` (constant already exists as `TaskConstants.TASK_TYPE_DATA_QUALITY`).
- Add module to `yak-ops-task-plugin/pom.xml` and `yak-ops-task-all/pom.xml`.
- Add a compile dependency on `yak-ops-task-data-quality` in `yak-ops-api/pom.xml` for building and
  validating task parameters (mirroring the existing explicit `yak-ops-task-data-sync` dependency), and
  keep runtime packaging via `yak-ops-task-all` for API/standalone/worker.
- Add `DATA_QUALITY` to `yak-ops-api/src/main/resources/task-type-config.yaml` (universal or other
  category; document the chosen category).

### 6.2 `DataQualityParameters extends AbstractParameters`

Fields:

- `monitorId`, `monitorName`
- `datasource` (datasource ID), `type` (DbType name)
- `database`, `table`, `tableCnName`
- `whereClause`
- `ruleFailureAction`
- `rules`: rule snapshots
  - `ruleId`, `ruleName`, `templateCode`, `ruleType`, `ruleScope`, `qualityDimension`
  - `columnName`, `comparisonOperator`, `threshold`, `thresholdEnd`, `enumValues`, `customSql`
  - `enabled`, `sortOrder`
- `queryTimeoutSeconds` (optional bounded default, e.g. 300)

Behavior:

- `checkParameters()` performs structural validation only (no repository lookups): datasource > 0, type
  valid, table non-blank, rules structure valid.
- `getResources()` returns `ResourceType.DATASOURCE` with `datasource` ID so
  `TaskExecutionContextFactory` injects `DataSourceParameters` into Worker execution and
  `TaskDatasourcePermissionChecker` validates project datasource ownership during workflow
  create/update/online.
- `getResources()` must be side-effect free and safe when called by API validation/checkers.

### 6.3 SQL compiler and evaluator

Port the v0.1.0 `QualitySqlCompiler` / `QualityMetricEvaluator` behavior into the task plugin module:

Rule types:

- `TABLE_ROW_COUNT`: `COUNT(*)` over target table + optional safe WHERE.
- `COLUMN_NOT_NULL`: non-null percentage over target table.
- `COLUMN_UNIQUE`: distinct non-null percentage over target table.
- `COLUMN_RANGE`: count of rows outside `[min, max]`, expected `0`.
- `COLUMN_ENUM`: count of non-null values outside allowed enum set, expected `0`.
- `CUSTOM_SQL`: single read-only `SELECT`, first row/first column numeric metric; supports
  `${table}`, `${column}`, `${where}` substitution.

Safety rules:

- Only a single `SELECT` statement is allowed; reject `;`, `--`, `/*`, `*/`, and DML/DDL keywords.
- WHERE fragments are validated similarly.
- Identifiers come from modeling metadata and are quoted according to the target `DbType`
  (e.g. backticks for Doris/MySQL/StarRocks/ClickHouse, double quotes for PostgreSQL/Oracle/DB2).
- Table reference is built from target database/schema/table using the stored metadata; no arbitrary
  table name from rule input.
- Thresholds/operators support `GT`, `GTE`, `EQ`, `LTE`, `LT`, `BETWEEN`; evaluation uses `BigDecimal`.
- Parameter placeholders: reuse existing `prepareParamsMap` resolution conventions from `SqlTask`/
  `CuringParamsServiceImpl` for scheduling/business parameters; keep quality placeholders explicit and
  do not introduce a second template system.

### 6.4 `DataQualityTask`

- `init()` parses `DataQualityParameters` and validates it.
- `handle()`:
  - opens one JDBC connection per execution using
    `DataSourceClientProvider.getAdHocConnection(dbType, connectionParam)` from the injected datasource
    resource parameters (`DataSourceUtils.buildConnectionParams`);
  - executes rules sequentially; for each rule records SQL, expected value, metric, result, duration,
    and error;
  - on `STOP`, after a non-`PASSED` result, records remaining rules as `NOT_RUN` with a reason instead
    of silently skipping them;
  - sends a `START` report before executing rules and a `FINAL` report in a `finally`/catch path,
    including partial/error state;
  - returns exit code success only when final result is `PASSED`; `NOT_PASSED`/`ERROR` fail the task
    and propagate to workflow status;
  - logs rule execution details for the existing task log viewer, without logging datasource
    credentials or raw connection parameters.
- `cancel()` closes/cancels the active JDBC statement/connection (best effort) so workflow stop/kill
  behaves consistently.

### 6.5 Worker → Master execution reports

Mirror the DataSync RPC report pattern:

- New RPC interface in `yak-ops-extract-master`, e.g. `IDataQualityReportListener` with
  `@RpcService`/`@RpcMethod`, plus request/ack transport classes.
- Worker-side `DataQualityReportPublisher` calls
  `Clients.withService(IDataQualityReportListener.class).withHost(context.getWorkflowInstanceHost())`.
- Master-side `DataQualityReportListenerImpl` (`@Component`) delegates to
  `DataQualityExecutionReportService` in `yak-ops-service`.
- `DataQualityExecutionReportService` (interface + Impl extending common `BaseServiceImpl`) validates and
  persists reports:

  - validate task instance is `DATA_QUALITY`, belongs to the reported `projectCode`, and matches the
    monitor/task identity;
  - START: create/update execution record (prefer pre-created `executionNo` from
    `prepareParamsMap.get("qualityExecutionNo")`; otherwise generate idempotently from task instance);
  - FINAL: write rule execution rows, derive final counts/result, update execution status/result/
    timestamps/duration/error, update monitor last-result projection; repeated FINAL reports are
    idempotent (do not duplicate rule rows);
  - rule result semantics: `ERROR` if any rule errored/worker error; else `NOT_PASSED` if any rule
    failed; else `PASSED`; `NOT_RUN` remains distinct and is counted separately.

Report reliability and reconciliation:

- Worker retries transient RPC failures; if the authoritative FINAL report cannot be delivered, the
  task must fail (even for `PASSED`) so quality evidence is not silently lost.
- If a task fails/killed/times out before the Worker sends FINAL (queue rejection, dispatch failure,
  worker crash, kill), Master task lifecycle handlers for `DATA_QUALITY` call an idempotent
  `finalizeUnreported(taskInstanceId, reason)` path to move `WAITING`/`RUNNING` executions to
  `FAILED` and update monitor last result to `ERROR`. This prevents executions staying stuck forever.
- API manual run failures (e.g. workflow trigger exception) mark the pre-created execution `FAILED`.

### 6.6 Manual-run execution number handoff

Manual run pre-creates a `WAITING` execution with `execution_no` and passes
`{"qualityExecutionNo":"<executionNo>"}` via the existing workflow start parameters. `CuringParamsServiceImpl`
merges command/start parameters into `TaskExecutionContext.prepareParamsMap`; the plugin reads the
property and includes it in reports. Scheduled runs and user-workflow nodes do not have this start
parameter; the report service generates/links an execution number by task instance and derives
`triggerType` (`SCHEDULE` when schedule time is present, otherwise `WORKFLOW`/`MANUAL` as appropriate).
This handoff must be covered by a test of the Master `TaskExecutionContextFactory`/prepare-params path.

---

## 7. Monitor Workflow, Schedule, and Alert Lifecycle

### 7.1 Hidden monitor workflow

Following the DataSync pattern, each monitor owns one hidden task/workflow pair:

- Task definition: `taskType = DATA_QUALITY`, `taskParams = JSON(DataQualityParameters snapshot)`.
- Workflow definition: single node, name `data_quality_<taskCode>`,
  `WorkflowExecutionTypeEnum.SERIAL_DISCARD`.
- `monitor.task_code` and `monitor.workflow_definition_code` record the pair.
- Creation uses `WorkflowDefinitionService.createWorkflowDefinition` so task parameter validation
  (`TaskPluginManager.checkTaskParameters`) and datasource permission checks
  (`TaskDatasourcePermissionChecker`) run as for any workflow.

### 7.2 Lifecycle and edit rule (reviewed correction)

The existing `WorkflowDefinitionServiceImpl.updateWorkflowDefinition` rejects `ONLINE` workflows, and
`deleteWorkflowDefinitionByCode` requires an offline schedule and no active workflow instances. The
design therefore uses explicit lifecycle operations:

- **Create**: validate target metadata/rules/settings; insert monitor row; create hidden task/workflow
  in `OFFLINE` state. If the create request sets `enabled = true`, online the workflow and sync
  schedule after creation in the same service flow.
- **Update**: only allowed while the monitor is disabled (hidden workflow `OFFLINE`) and no active
  execution exists. Attempting to update an enabled monitor returns the existing workflow
  edit-not-allowed business error. Update monitor/rules/settings and create a new workflow version.
- **Enable** (`POST .../monitors/{id}/enable`): validate rules/target, put workflow `ONLINE` via
  `WorkflowDefinitionService.onlineWorkflowDefinition`; if settings are `SCHEDULE`, create/sync the
  schedule after the workflow is online using `SchedulerService`.
- **Disable** (`POST .../monitors/{id}/disable`): offline the schedule and workflow (existing
  `offlineWorkflowDefinition` also offlines the schedule); reject if an active workflow instance is
  running.
- **Delete**: only when disabled/stopped and no active execution; delete schedule if present, delete
  the hidden workflow via `WorkflowDefinitionService.deleteWorkflowDefinitionByCode`, then delete
  monitor/rules/settings. Existing workflow deletion removes associated workflow/task instances and
  alerts for the hidden monitor workflow; quality execution/rule execution tables are separate and
  retain historical quality evidence. Per existing service behavior, deletion requires the workflow
  creator or system admin (same constraint as DataSync).

### 7.3 Manual run

`POST /projects/{projectCode}/data-quality/monitors/{id}/run`:

1. Require project write permission, monitor exists/enabled (workflow online), at least one enabled
   rule, and no active execution (`quality_execution` WAITING/RUNNING and active workflow instance
   check).
2. Insert `WAITING` execution row with generated `executionNo`, snapshot target metadata, operator,
   queued time, `triggerType = MANUAL`.
3. Call existing `ExecutorService.triggerWorkflowDefinition` (`START_PROCESS`) with login user,
   project code, workflow code, `failureStrategy = END`, warning settings from monitor settings
   (`warningType`, `warningGroupId`), and start params `qualityExecutionNo`.
4. On trigger exception, mark execution `FAILED`; on success store workflow instance ID/return it.

### 7.4 Scheduled run

- Settings `run_mode = SCHEDULE` with Quartz cron expression validated by `CronUtils` (reuse the
  existing schedule UI/cron format, not Spring cron).
- On enable, build a `ScheduleParam` with:
  - `crontab` = monitor cron
  - `startTime` = configured start or now
  - `endTime` = configured end or a far-future default
  - `timezoneId` = configured timezone or existing project/session default
  - `missedFirePolicy` = existing default/client value
- Create/update the existing `Schedule` for the hidden workflow via `SchedulerService` after workflow
  is online, then online the schedule.
- Schedule trigger carries `warningType`/`warningGroupId` and worker group/tenant settings; execution
  records are produced by Worker reports with `triggerType = SCHEDULE`.
- On disable/delete, offline and remove/cleanup the schedule consistent with existing scheduler APIs
  (`updateSchedule` rejects `ONLINE` schedules, so any update must offline first or go through the
  disable→edit→enable lifecycle).

### 7.5 Alerts

Reuse the existing `AlertGroup` / `WorkflowAlertManager` mechanism; do not add a quality-specific alert
table or notification channel implementation.

- Manual trigger passes monitor `warningType`/`warningGroupId` through `WorkflowTriggerRequest`.
- Schedule stores `warningType`/`warningGroupId`; `WorkflowScheduleTrigger` populates them on the
  workflow instance.
- If `warningType != NONE`, validate that `warningGroupId` exists and has channels using the same
  `AlertDao`/`AlertGroupDao` validation as DataSync.
- Task failure (`NOT_PASSED`/`ERROR`) fails the task/workflow and therefore produces existing
  task/workflow alerts and Operations visibility.

---

## 8. Data Development and Operations Integration

### 8.1 Data Development node

- Add `DATA_QUALITY` to `task-type-config.yaml`; the workflow node selector already loads published
  task types from `/task-plugins/types` and displays registered SPI types.
- Add `DATA_QUALITY` badge icon in `task-type-badge-icon.tsx`.
- Add dedicated editor `app/data-development/task-editor/data-quality/`:
  - load enabled monitors for the current project;
  - show target published table and rule summary;
  - save a frozen monitor snapshot into the node's `taskParams` (via a monitor snapshot endpoint);
  - support refreshing/updating the snapshot to the latest monitor definition.
- In the workflow editor dispatch (`task-editor.tsx`), route `DATA_QUALITY` to the dedicated editor.
- Node execution uses the same Worker plugin/report path; failure makes the node fail and blocks
  downstream according to the workflow failure strategy. Updating a monitor does not rewrite existing
  workflow task snapshots.

### 8.2 Operations

- `DATA_QUALITY` workflow/task instances automatically appear in existing workflow/task instance
  lists, logs, and alerts.
- Quality execution detail links to `workflow_instance_id` / `task_instance_id` and existing task log
  endpoints.
- Operations task type filters/badges recognize `DATA_QUALITY`.
- Optional enhancement: Operations overview recent-quality-failures link/card pointing to filtered
  quality executions.
- Deleting a hidden monitor workflow follows existing workflow deletion semantics; quality execution
  history remains in quality tables.

---

## 9. API Contract

Prefix: `/projects/{projectCode}/data-quality`

Use `BaseController`, `Result<T>`, `PageInfo<T>`, `checkPageParams`, `Page`/`IPage`. Simple parameters
use `@RequestParam`/`@PathVariable`; only complex nested payloads use `@RequestBody` DTOs. Read/list
endpoints use `GET` with query parameters so project-access classification stays read-only.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/tables` | Paginated published modeling tables (`keyword`, `pageNo`, `pageSize`) |
| GET | `/tables/{dimensionTableId}` | Published table metadata + fields |
| GET | `/monitors` | Paginated monitors (`keyword`, `enabled`, `lastResult`, `dimensionTableId`, paging) |
| POST | `/monitors` | Create monitor (complex DTO: rules + settings) |
| GET | `/monitors/{id}` | Monitor detail |
| PUT | `/monitors/{id}` | Update monitor while disabled (complex DTO, revision check) |
| POST | `/monitors/{id}/enable` | Enable monitor / online hidden workflow / sync schedule |
| POST | `/monitors/{id}/disable` | Disable monitor / offline schedule & workflow |
| POST | `/monitors/{id}/run` | Manual run |
| DELETE | `/monitors/{id}` | Delete monitor while stopped |
| GET | `/monitors/{id}/task-params` | Frozen snapshot for a Data Development node |
| GET | `/executions` | Paginated execution records (filters: monitor, status, result, trigger, time) |
| GET | `/executions/{executionNo}` | Execution detail + rule results |
| GET | `/overview` | Quality overview summary/trends/recent failures |
| GET/POST/PUT/DELETE | `/templates/**` | Rule template library (phase-dependent custom templates/folders) |

Backend rules:

- Read permission: `projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null)`.
- Write permission: `projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode)`.
- Quality controller only receives params, validates basics, calls Service; no DAO/SQL/business logic.
- New audit types in `AuditType` + `@OperatorLog` for monitor create/update/enable/disable/delete/run
  and template mutations.
- Responses never include datasource connection credentials or raw sensitive task params.

---

## 10. Frontend Plan

Follow `yak-ops-ui/FRONTEND_RULES.md` and existing DataSync/Data Modeling feature structure.

### 10.1 Domain and services

- `app/data-quality/` owns quality pages and interaction state:
  - `overview/`
  - `tables/` (published modeling tables + monitor summaries)
  - `monitors/list/`, `monitors/editor/`, `monitors/detail/`
  - `executions/list/`, `executions/detail/`
  - `templates/` (phase-dependent)
- `service/data-quality/` owns API types/adapters using `service/http/HttpUtils`; no App imports.
- TanStack Query for server data with project/user-scoped keys; URL owns shareable filters/tabs/paging;
  polling stops when execution leaves RUNNING/WAITING or page hides/unmounts.
- Yak UI components and semantic Tailwind tokens; compact forms with domain-owned validation.
- Keep files split by responsibilities (editor sections, rule panel, execution detail sections) rather
  than page-owned mega hooks.

### 10.2 Navigation and routes

- `app/layout/navigation.ts`: add `DATA_QUALITY_PRODUCT_LABEL` and navigation, product menu/launcher
  entry and appropriate favorites/shortcut entries.
- `app/router/AppRouter.tsx`: protected routes and `AUTHENTICATED_PATHS` for `/data-quality/**`.
- `app/layout/document-title.ts`: titles for quality routes.
- Backend `SpaFallbackFilter.SPA_ROUTE_PREFIXES`: add `/data-quality`.

### 10.3 Data Development integration UI

- `task-editor.tsx`: branch for `DATA_QUALITY`.
- `task-editor/data-quality/`: monitor selector, target/rule summary, snapshot refresh, save into
  `taskParams`.
- `task-type-badge-icon.tsx`: `DATA_QUALITY` icon/color.

### 10.4 Operations integration UI

- Show `DATA_QUALITY` task type label/icon in task-instance records and workflow instance views.
- Quality execution detail links to existing workflow instance/task log views.
- No separate alert configuration UI besides selecting existing alert group/`warningType` in monitor
  settings, reusing existing components/APIs.

---

## 11. Security, Consistency, and Correctness Invariants

- Targets only from dimension-modeling published tables; column validation against modeling fields.
- Custom SQL and WHERE fragments strictly read-only; single statement; identifier quoting; no
  arbitrary table injection.
- Quality execution evidence is immutable snapshots: worker reports include monitor/target snapshot so
  later monitor edits/deletes do not rewrite historical executions.
- Single active execution per monitor; manual run and enable/disable/delete respect active workflow
  instance checks.
- Execution status/result semantics are distinct; `ERROR` and `NOT_RUN` are not collapsed into
  `NOT_PASSED`.
- Snapshot execution during monitor disable/edit does not mutate running workflows; versioned workflow
  definitions keep frozen snapshots.
- Background report service validates project/task identity and is idempotent; missing final reports
  are reconciled from Master task failure/kill lifecycle.
- No plaintext credentials in UI/API/logs; datasource connection params remain inside Master/Worker
  execution context and datasource plugin.
- All multi-step writes use `@Transactional(rollbackFor = Exception.class)`; audit log entries for
  resource mutations; Spotless formatting.

---

## 12. Testing and Verification

### Backend

- `DataQualitySqlCompiler`/`DataQualityMetricEvaluator` unit tests:
  - all six rule types, operators, numeric precision, range/enum/not-null/unique semantics;
  - identifier quoting for relevant `DbType`s;
  - unsafe SQL/WHERE/column rejection;
  - `STOP`/`CONTINUE` and `NOT_RUN` evidence.
- `DataQualityParameters` tests: validation, `getResources()` datasource declaration,
  `TaskDatasourcePermissionChecker` integration.
- `DataQualityTask` tests with mocked JDBC/datasource (and/or H2 datasource plugin) covering connection
  failure, rule error, report failure, cancel.
- `DataQualityExecutionReportService` tests: idempotent START/FINAL, status/result aggregation, monitor
  projection, cross-project/task-type rejection, unreported-task reconciliation via Master lifecycle.
- Monitor service tests: published modeling metadata validation, workflow create/update/online/offline
  lifecycle, schedule sync, active run guard, revision checks, delete behavior.
- Controller tests for project auth, paging params, simple params, DTO boundaries.
- H2 schema/DAO integration tests for all new tables and the published-table paginated query with
  `ProjectCodeContext`; verify SQL equivalents for MySQL/PostgreSQL/H2 files.
- Build/test affected modules with Maven; run Spotless; run
  `python3 yak-ops-openapi/scripts/check_sync_architecture.py` and
  `python3 yak-ops-openapi/scripts/check_agent_operations.py` before commit (per `AGENTS.md`).

### Frontend

- `npm run format:check`, `npm run typecheck`, `npm run build` (report actual results).
- Manual verification record for:
  - published modeling table listing and stale metadata indication;
  - monitor create/edit/enable/disable/delete lifecycle;
  - manual run, scheduled run, execution record and rule-level evidence;
  - Data Development `DATA_QUALITY` node selection, snapshot save, failure blocking downstream;
  - Operations workflow/task instance visibility, logs, alerts;
  - cross-project isolation and permission denial.

---

## 13. Phased Delivery

### Phase 1 — Core backend and quality workspace

1. SQL schemas (MySQL/PostgreSQL/H2) + entities/mappers/DAOs.
2. Published dimension-table metadata service/API and project interceptor.
3. `DATA_QUALITY` task plugin module + compiler/evaluator + Worker JDBC execution.
4. RPC transport, Master listener, `yak-ops-service` execution report service and reconciliation.
5. Monitor CRUD/lifecycle endpoints, hidden workflow creation, manual run, schedule sync.
6. Quality UI: monitor list/editor/detail, published table picker, execution records/detail.

### Phase 2 — Data Development and Operations integration

1. `DATA_QUALITY` task node editor, task type config, badge icon, snapshot refresh.
2. Operations task type labels/links, log/workflow-instance links, optional overview card.
3. Alert group/warning configuration validation and end-to-end alert verification.
4. Quality overview page and trends.

### Phase 3 — Template library and enhancements

1. Custom rule templates and template folders (full v0.1.0 parity if still desired).
2. Modeling publish-success shortcut to quality configuration.
3. Additional quality analytics/trend refinements, documentation updates.

---

## 14. Open Decisions / Defaults

Unless product owners request otherwise, the plan proceeds with these defaults:

1. Published target = latest successful modeling publish record per dimension table.
2. Alerting reuses existing `AlertGroup`/`WarningType`; no quality-specific alert table.
3. Scheduling reuses existing Quartz `Schedule` and `CronUtils`; no new scheduler.
4. Monitor definition edits require monitor disabled; enable/disable explicitly sync workflow and
   schedule.
5. Custom template library is Phase 3; Phase 1/2 deliver built-in rule types + custom SQL rules.
6. Existing hidden-workflow deletion ownership constraint (workflow creator/system admin) is accepted
   initially, matching DataSync behavior; a future change can relax it for project admins if needed.

See [design-review.md](./design-review.md) for the deep review findings and how the plan was revised.