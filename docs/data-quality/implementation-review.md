# Data Quality Implementation Review

Review target: implementation of [README.md](./README.md) phases 1–3.
Baseline: `main` at `89f8bc5474` plus the working-tree changes for this feature.
Review method: after each phase, independent backend/frontend deep review passes were run against the
design documents, `AGENTS.md`, and `yak-ops-ui/FRONTEND_RULES.md`; findings were fixed and re-verified.

## 1. Phase Summary

### Phase 1 — Core backend and quality workspace

Delivered:

- MySQL/PostgreSQL/H2 schemas for the seven quality tables, DAO entities/mappers/repositories, and
  project-scoped metadata reads over published dimension-table metadata.
- `DATA_QUALITY` Worker task plugin with frozen monitor snapshots, dialect-aware read-only SQL
  compilation, metric evaluation, JDBC execution, cancellation, timeout, and START/FINAL reporting.
- Worker → Master RPC reporting, idempotent report persistence, manual run handoff, and lifecycle
  reconciliation when a task fails/kills/times out before reporting.
- Monitor CRUD/lifecycle APIs using hidden `data_quality_<taskCode>` workflows, existing Quartz
  schedules, existing alert groups, project permissions, and audit logging.
- Quality UI workspace: overview, published tables, monitor list/editor/detail, execution list/detail,
  routing/navigation/document titles.

Review fixes applied:

- Source metadata queries moved to `QualityMetadataMapper.xml` with explicit project predicates and
  documented tenant-bypass invariant; cross-project isolation covered by H2 tests.
- Monitor create/enable/disable/delete no longer performs Quartz mutations inside rollback
  transactions; enable failures compensate offline workflow/schedule, and create-with-enable cleans up
  the created monitor if enabling fails.
- Monitor run admission creates the WAITING execution inside a monitor-row-locked transaction;
  trigger failures use conditional `markFailedIfUnlinked` to avoid clobbering worker-started runs.
- Report finalization persists the execution before rule rows and supports FINAL-without-START.
- Report validation checks task instance project/type, monitor identity, workflow instance identity,
  and idempotent terminal handling; retry/failover attempts can take over a superseded execution.
- Master failed/killed/fatal/timeout handlers reconcile unreported executions and propagate transient
  failures for event-bus retry; timeout handler no longer falls through `WARNFAILED`.
- Retry/failover no longer strands previous executions; monitor last-result projection is timestamp
  guarded against out-of-order completion.
- SQL compiler blocks comments/DML/DDL/UNION/INTO/OUTFILE/FOR UPDATE/dangerous functions while ignoring
  quoted literals/identifiers; connection cleanup moved to `finally`.
- `warning_type` columns aligned with `WarningType` integer enum; PostgreSQL schema fixed.
- Rule snapshot now preserves `ruleId` via `@JsonAlias("id")` from monitor-rule snapshots.
- Monitor list/detail/editor URL guards, polling, busy-state handling, metadata loading errors, form
  scheduling bounds, and stale workflow-filter handling corrected.

### Phase 2 — Data Development and Operations integration

Delivered:

- `DATA_QUALITY` task-node editor with monitor selection, frozen snapshot, snapshot refresh, JSON
  preview, single-node run/stop, and common task settings.
- `DATA_QUALITY` task type config, badge icon, task-type labels, lazy editor routing.
- Operations visibility for quality workflow instances/schedules/tasks with monitor name resolution,
  business-type labels, and monitor links.
- Quality overview metrics/recent failures and 14-day trend strip; alert-group/channel validation.
- Hidden monitor workflows excluded server-side from workflow-definition paging and name lookup, so
  Data Development selectors do not lose slots to generated workflows.
- Operations schedule lifecycle protection: quality-managed schedules are read-only in UI and direct
  scheduler online/offline attempts are rejected while the monitor is enabled.

Review fixes applied:

- Task text editor snapshot parsing validates full snapshot/rule shapes instead of casting malformed
  data; snapshot request sequences prevent stale responses after monitor changes.
- Data Development refresh reports monitor-list failures; save/run block while snapshot loading.
- Template selection in monitor rules handles template load errors and rejects missing/disabled
  template references instead of silently rewriting them.
- Trend bars use definite-height containers; filter controls and chart expose accessible labels.
- Polling no longer shows the table loading overlay on every background refresh.
- Hidden monitor workflow filtering moved to explicit workflow-code `NOT EXISTS` predicates in workflow
  definition queries; name-regex filtering removed from Data Development selectors.
- Quality task-log panel reuses the shared `getTaskInstanceLog` service.
- Operations metadata lookups include user/project scope, error/retry handling, and no broken links
  for unresolved hidden workflows.
- Run history hides generated quality-monitor workflows; monitor detail shows localized warning labels;
  invalid route IDs navigate to list pages with correct action labels.
- Decimal thresholds are submitted as decimal strings to preserve `DECIMAL(30,10)` precision.
- Dark-theme tokens override field labels and control borders.

### Phase 3 — Template library, publish shortcut, and refinements

Delivered:

- Project-scoped custom rule templates and template folders with DAO/service/API CRUD, audit logging,
  built-in code-defined templates, and explicit unfiled/all-folder listing contracts.
- Template library UI at `/data-quality/templates` with folder tree, template table, create/edit/delete
  modals, and navigation/document-title integration.
- Monitor rule editor template preset selector; template references validated against project-enabled
  templates and applied defaults.
- Modeling Doris publish success keeps the dialog open with a direct “配置数据质量” shortcut to create a
  monitor for the just-published dimension table.
- Operations workflow schedule API protection for enabled quality monitors.

Review fixes applied during Phase 3:

- Fixed template root listing to use an explicit `unfiled` contract (all templates for the node editor,
  unfiled + built-ins for template-library root).
- Added built-in template listing/filter coverage and template service tests.
- Added template-reference validation tests; template form validation covers range, enum, custom SQL,
  and BETWEEN defaults.

## 2. Verification

Executed checks (Java 21, Maven 3.9):

- `./mvnw -pl yak-ops-dao,yak-ops-service,yak-ops-api,yak-ops-task-plugin/yak-ops-task-data-quality -am test -Dtest='DataQuality*,Quality*Test*' -Dsurefire.failIfNoSpecifiedTests=false -DargLine='-Dnet.bytebuddy.experimental=true'` — passed (includes H2 schema/DAO tests, report service tests, monitor/template service tests, controller audit test, Worker plugin H2 execution and SQL safety tests).
- `./mvnw -pl yak-ops-api -am test -Dtest='SchedulerServiceTest' ...` — passed.
- `./mvnw -pl yak-ops-api,yak-ops-master,yak-ops-task-plugin/yak-ops-task-data-quality -am -DskipTests compile` — passed.
- Spotless: all files added/modified by this feature pass `spotless:check`; pre-existing violations remain
  in unrelated files (e.g. `Constants.java`, `DaoConfiguration.java`, `DataSyncExecutionReportServiceImpl.java`).
- Frontend: `npm run typecheck` — passed; `oxlint` on touched/new quality files — 0 warnings/errors;
  `npm run build` — passed. New quality files pass `oxfmt --check`; global `format:check` still reports
  pre-existing unformatted files outside this feature.

Not executed in this environment: live MySQL/PostgreSQL schema execution and browser-based UI
walkthrough against a running API/Worker/Master stack. SQL dialects were reviewed against existing
migration conventions and H2 integration tests; manual UI verification remains a release-environment
checklist item.