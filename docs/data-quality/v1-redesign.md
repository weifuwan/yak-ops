# Data Quality V1 Redesign

Status: Implemented (V1 basic closed loop). Follow-up iterations are planned in
[v2-plan.md](./v2-plan.md). This document supersedes the earlier V0 implementation plan for the
Data Quality product area. It keeps the roadmap goal:

> Explore more complete data quality management and validation workflows.
> Connect quality checks more closely with data development and operations.

V1 uses DataWorks' workflow concepts (rules as assets, rule templates, monitors, production-node
triggering, graded results) as a product reference, but implements only the basic closed loop.
Advanced capabilities are intentionally deferred to later iterations.

> Note: the monitor trigger mode and production-node binding described below were removed in V2.0.
> Quality monitors no longer select workflow/task nodes; scheduled execution is owned by a
> `DATA_QUALITY` task node in the user workflow, scheduled on the workflow's Worker. Manual test runs
> remain available on the monitor list.

## 1. Scope

### 1.1 V1 goals

- Published modeling tables remain the only quality target source.
- Rules are first-class assets attached to one published model and optional field. Rules can exist
  without a monitor and are associated to monitors through a relation table.
- A built-in rule template catalog provides the basic checks:
  - table row count (fixed value / greater than zero);
  - column null count (fixed value / must be zero);
  - column duplicate count (fixed value / must be zero);
  - numeric range check;
  - enum value check;
  - custom read-only SQL.
- Rule threshold levels are structured as `NORMAL / ORANGE / RED`, each with an operator and a
  decimal value. V1 templates expose `NORMAL` and `RED`; `ORANGE` is supported by the result model
  and policy matrix so later templates do not require a schema redesign.
- Monitors contain basic settings, a set of rules, a trigger mode (`MANUAL` / `PRODUCTION_NODE`),
  production workflow-node bindings, an issue policy (block/alert combinations) and one alert group.
- Production trigger binds existing workflow task nodes (`workflowDefinitionCode + taskCode`). When
  the node succeeds, a quality execution is created and run asynchronously on Worker.
- Worker executes the existing `DATA_QUALITY` plugin against aggregate SQL. Execution results are
  graded as `PASSED / ORANGE / RED / CHECK_FAILED / RUN_NOT`.
- Run records provide rule-level and monitor-level views, monitor run detail, per-rule current run
  detail, rule history and a link to the existing task log.
- Quality alerts reuse the existing alert group/plugin delivery infrastructure.

### 1.2 Explicitly deferred

- Real downstream workflow blocking (requires a Master workflow state-machine quality gate).
- A `DATA_QUALITY` node manually dragged into Data Development workflows; V1 uses production-node
  binding instead.
- Batch rule wizard by template, rule test run from rule management, comparison datasets,
  period/fluctuation/dynamic thresholds, smart dynamic threshold, problem data retention.
- Rule/monitor tags, subscriptions per recipient, batch owner transfer, auto-oncall, noise
  reduction, AI rule generation, quality dashboard/report templates, issue-processing workflow.

## 2. Domain Model

### 2.1 Published model target

- Target identity is `dimension_table_id` from `t_yak_ops_dimension_table` with `submit = true`.
- The physical target is the latest successful publish row in
  `t_yak_ops_dimension_table_publish` ordered by `create_time DESC, id DESC`.
- Rule field names must exist in `t_yak_ops_dimension_table_fields`.
- Execution records and Worker snapshots freeze the resolved physical target for that run.
  Republishing a model changes later runs, not historical evidence.

### 2.2 Rule template catalog

Built-in, code-defined in `yak-ops-task-data-quality`. Each template defines code, name, category,
quality dimension, scope, description, parameter schema and default threshold levels. Custom
templates and template folders are deferred.

### 2.3 Rule

Persisted in `t_yak_ops_quality_rule`:

- project, target published model, optional field, rule name, template code/name;
- scope, quality dimension, severity (`STRONG` / `WEAK`), enabled flag, description;
- `thresholds_json`: list of `{level, operator, value}`; `threshold_summary` for list display;
- `params_json`: template-specific parameters (range min/max, enum values, custom SQL);
- owner (model director when available, otherwise creator), config source and audit fields.

### 2.4 Monitor

Persisted in `t_yak_ops_quality_monitor`:

- name, description, target model, optional scope `where_clause`, owner;
- trigger type (`MANUAL` / `PRODUCTION_NODE`);
- `block_policy_json` / `alert_policy_json` (combinations of `STRONG|WEAK` × `RED|ORANGE|CHECK_FAILED`);
- optional `alert_group_id`, worker group and tenant code;
- hidden execution workflow identifiers (`task_code`, `workflow_definition_code`), revision and
  latest-result projection.

Relations:

- `t_yak_ops_quality_monitor_rule`: monitor-rule association. Rules are not copied into monitors.
- `t_yak_ops_quality_monitor_trigger`: bound production nodes with workflow/task name snapshots.

A table may have multiple monitors. Deleting a monitor deletes its relations/triggers and hidden
workflow, but keeps the independent rules.

### 2.5 Execution evidence

`t_yak_ops_quality_execution` stores the frozen target, monitor/owner/where snapshot, business date,
trigger source, hidden workflow/task instance ids, execution status, overall check result, graded
rule counters, issue disposition, task parameter snapshot (`task_params_snapshot`) and timing.

`t_yak_ops_quality_rule_execution` stores one rule snapshot result per execution: rule metadata,
threshold summary, check result, issue disposition, metric value, result message, executed SQL,
error, timing. It supports both monitor run detail and rule run-record views.

### 2.6 Enums

- `DataQualityCheckResult`: `PASSED`, `ORANGE`, `RED`, `CHECK_FAILED`, `RUNNING`, `NOT_RUN`.
- `DataQualityExecutionStatus`: `WAITING`, `RUNNING`, `SUCCESS`, `FAILED`, `CANCELED`.
- `DataQualityTriggerType`: `MANUAL`, `PRODUCTION_NODE`.
- `DataQualityRuleScope`: `TABLE`, `COLUMN`.
- `DataQualitySeverity`: `STRONG`, `WEAK`.
- `DataQualityThresholdLevel`: `NORMAL`, `ORANGE`, `RED`.
- `DataQualityQualityDimension`: completeness, accuracy, consistency, timeliness, uniqueness,
  validity, custom.
- `DataQualityIssueDisposition`: none, alert, block, block and alert.

## 3. Trigger and Execution Chain

```text
Manual run / production node success
        │
        ▼
QualityMonitorExecutionService.prepareExecution
  ├── validates monitor + enabled rules
  ├── resolves latest published modeling metadata
  ├── builds frozen snapshot (target, rules, policy)
  └── inserts WAITING execution
        │
        ▼
Trigger hidden DATA_QUALITY workflow (start param qualityExecutionNo)
        │
        ▼
Master TaskExecutionContextFactory replaces skeleton task params with execution snapshot
        │
        ▼
Worker DATA_QUALITY plugin compiles template SQL, evaluates thresholds, reports START/FINAL
        │
        ▼
Master DataQualityReportService persists graded results, dispositions and sends quality alert
```

- Producing monitor hidden workflows are excluded from workflow lists and are not schedulable.
  They are execution carriers only.
- Editing a monitor or rule does not rewrite hidden workflow definitions: each execution snapshots
  the current configuration at trigger time.
- Manual run rejects when another execution of the monitor is active.
- Production trigger is idempotent per `(monitor_id, source_task_instance_id)` and skips when the
  monitor already has an active execution. It never fails the producing workflow task.
- Missing FINAL reports are reconciled from Master task failure/kill/timeout handlers.

## 4. Worker Template Engine

- Snapshot rules contain template code, thresholds and template params.
- Compiler builds safe, single-statement aggregate SQL with dialect quoting. Scope WHERE fragments
  and custom SQL use the existing read-only SQL validation.
- Evaluator checks thresholds in severity order `RED → ORANGE → NORMAL`; the first matching
  condition decides the result (`NORMAL` maps to `PASSED`). No match yields `CHECK_FAILED`.
- Worker sends START before executing and FINAL in all completion paths. A final delivery failure
  fails the task; lifecycle handlers reconcile missing reports.
- Worker task exit code is success once the FINAL report is accepted; quality outcomes are data,
  not infrastructure failures.

## 5. API Surface

Prefix: `/projects/{projectCode}/data-quality`

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/tables` | Published models with rule/monitor coverage counts |
| GET | `/tables/{dimensionTableId}` | Published model detail + fields |
| GET | `/rule-templates` | Built-in template catalog |
| GET | `/rules` | Paginated rule list with filters |
| POST | `/rules` | Create a rule |
| GET/PUT/DELETE | `/rules/{id}` | Rule detail/update/delete |
| POST | `/rules/batch-status` | Batch enable/disable rules |
| GET | `/monitors` | Paginated monitor list |
| POST | `/monitors` | Create monitor with existing/new rules |
| GET/PUT/DELETE | `/monitors/{id}` | Monitor detail/update/delete |
| POST | `/monitors/{id}/run` | Manual run |
| GET | `/monitor-trigger-nodes` | Online workflow task nodes available for binding |
| GET | `/executions` | Monitor-level execution records |
| GET | `/executions/{executionNo}` | Monitor execution detail with rule results |
| GET | `/rule-executions` | Rule-level run records |
| GET | `/rules/{id}/executions` | Rule run history |
| GET | `/overview` | Basic overview counts and recent runs |

## 6. Frontend Information Architecture (V1)

- 质量概览 (`/data-quality`)
- 规则列表 (`/data-quality/rules`)
- 规则模板库 (`/data-quality/templates`)
- 按表配置 (`/data-quality/tables`) → 表质量详情
  (`/data-quality/tables/:dimensionTableId`) with 规则管理 / 质量监控 tabs
- 质量监控 (`/data-quality/monitors`) and editor (`/data-quality/monitors/new|:id/edit`)
- 运行记录 (`/data-quality/executions`) and monitor run detail
  (`/data-quality/executions/:executionNo`)

The new-rule drawer supports template tree filtering, single/multiple rule cards, manual threshold
configuration and custom SQL. The add-existing-rules drawer filters candidate rules for the same
model. Production trigger nodes are selected inline as workflow + task node rows.

## 7. Security and Invariants

- All data-quality routes validate project permission; quality queries always filter `project_code`.
- Targets and fields come only from submitted modeling metadata with a successful publish.
- Worker and Master snapshots contain no datasource credentials.
- Custom SQL and WHERE clauses remain read-only and single-statement.
- Historical execution rows are immutable snapshots; edits to rules/monitors affect future runs.
- All multi-step writes are transactional; rule/monitor mutations are audited.

## 8. V1 Verification

- Plugin tests cover template compilation, threshold grading, SQL safety, Worker handling and
  report delivery (H2 datasource).
- Service tests cover metadata/rule/monitor validation, execution preparation/snapshot,
  report idempotency, reconciliation, alert disposition and production trigger idempotency.
- DAO H2 tests cover new tables and paginated queries with explicit project scope.
- Frontend typecheck, lint, format check and production build.
- Manual verification of basic pages/lifecycle if a local environment is available.