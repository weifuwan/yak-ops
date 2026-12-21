# Data Quality Design Review

Review target: [docs/data-quality/README.md](./README.md)
Review baseline: local `main` at `89f8bc5474` and `upstream/main` at `b4d677a3e5`
Review method: cross-check every plan assumption against the current backend/frontend code paths.

Conclusion: **Approved for Phase 1 after the revisions recorded below.** No blocking architectural issue
was found. Several details in the first draft were corrected because the existing workflow/scheduler
services enforce stricter lifecycle rules than the earlier draft assumed.

---

## 1. Findings and Resolutions

### R1 (High) — Online workflow and schedule edit constraints

**Evidence**

- `WorkflowDefinitionServiceImpl.updateWorkflowDefinition` rejects `ONLINE` workflows
  (`WORKFLOW_DEFINITION_NOT_ALLOWED_EDIT`).
- `DataSyncDefinitionServiceImpl.updateTask` explicitly blocks updates while the hidden workflow is
  online, checks expected revision, and calls `ensureStopped`.
- `SchedulerServiceImpl.updateSchedule` rejects `ONLINE` schedules.
- `SchedulerServiceImpl.insertSchedule` requires the workflow to be `ONLINE`
  (`ExecutorService.checkWorkflowDefinitionValid`).

**Issue in first draft**

The first draft implied monitor save/update could freely synchronize an enabled monitor's hidden
workflow and schedule. That would fail against existing services or require external Quartz
compensation inside a DB transaction.

**Resolution**

- Monitor definition edits are allowed only while disabled (hidden workflow `OFFLINE`) and no active
  execution exists.
- Add explicit enable/disable monitor operations that online/offline the hidden workflow and sync the
  existing `Schedule` after online. Disable offlines schedule and workflow through existing methods.
- Schedule changes follow the same disable → edit → enable flow; schedule creation happens only after
  the workflow is online.

### R2 (High) — Schedule format and projection semantics

**Evidence**

- `ScheduleParam` requires `startTime`, `endTime`, `timezoneId`, `crontab`.
- `CronUtils` parses **Quartz** cron expressions (`CronDefinitionBuilder.instanceDefinitionFor(QUARTZ)`),
  not Spring cron from `v0.1.0`.
- `Schedule` / Quartz owns next-fire runtime state; `SchedulerServiceImpl` updates/online schedules
  through existing APIs.

**Issue in first draft**

The plan referenced a stored `next_run_time` projection and was ambiguous about cron syntax.

**Resolution**

- Use Quartz cron and existing schedule validation/preview conventions; reuse the existing cron UI
  components where possible.
- Remove `next_run_time` from the monitor setting table to avoid dual schedule truth.
- Build `ScheduleParam` defaults (start time now, far-future end, timezone from request/default) in the
  quality service when enabling a scheduled monitor.

### R3 (High) — Worker result persistence and unreported execution states

**Evidence**

- `yak-ops-worker` has no DAO/platform DB dependency; this is why DataSync uses Worker → Master RPC
  (`RpcReportPublisher` → `IDataSyncReportListener` → `DataSyncReportListenerImpl` →
  `DataSyncExecutionReportService`).
- Master task lifecycle has `TaskFailedLifecycleEventHandler`, `TaskKilledLifecycleEventHandler`,
  `TaskTimeoutLifecycleEventHandler`, etc., while the Worker may fail before sending any report.

**Issue in first draft**

The first draft described Worker RPC reporting but did not define how an execution is finalized when a
task never reaches the Worker or is killed/timed out before the final report.

**Resolution**

- Worker sends START and FINAL reports; FINAL delivery failure fails the task even if checks passed.
- Add an idempotent `finalizeUnreported(taskInstanceId, reason)` path invoked from Master
  `DATA_QUALITY` task failure/killed/timeout/fatal lifecycle handling to move stuck
  `WAITING`/`RUNNING` executions to `FAILED` and update monitor last result.
- API manual-run trigger failures mark the pre-created execution `FAILED`.
- Report service validates task instance type/project and is idempotent for repeated/retried FINAL
  reports.

### R4 (High) — Task plugin validation, datasource authorization, and module wiring

**Evidence**

- `WorkflowDefinitionServiceImpl.generateTaskDefinitionList` calls
  `TaskPluginManager.checkTaskParameters(taskType, taskParams)` during workflow create/update.
- `TaskDatasourcePermissionChecker` calls `AbstractParameters.getResources()` and checks the referenced
  datasource belongs to the task's project.
- `TaskExecutionContextFactory` injects `DataSourceParameters` for `ResourceType.DATASOURCE` using
  `ProcessService.findDataSourceById`.
- `yak-ops-api` explicitly depends on `yak-ops-task-data-sync` for compile-time types, while runtime
  packaging uses `yak-ops-task-all`; `yak-ops-worker` also consumes `yak-ops-task-all` runtime.

**Resolution**

- `DataQualityParameters.getResources()` returns the target `ResourceType.DATASOURCE` ID and must be
  side-effect free; `checkParameters()` is structural so workflow creation validation passes.
- Add `yak-ops-task-data-quality` to `yak-ops-task-all` and as a compile dependency of `yak-ops-api`
  (mirroring DataSync), so API validation and datasource permission checks work.
- Monitor save also validates the datasource belongs to the current project before creating the
  hidden workflow.

### R5 (High) — Modeling read isolation and project context

**Evidence**

- `DaoConfiguration` applies `TenantLineInnerInterceptor` only to a fixed list of modeling tables and
  requires `ProjectCodeContext` when any modeling table is queried.
- `AppConfiguration` registers `ModelingProjectAccessInterceptor` only for
  `/projects/*/modeling/**`; it sets/clears `ProjectCodeContext` and checks read/write project
  permissions.

**Resolution**

- Register an equivalent interceptor for `/projects/*/data-quality/**` (or generalize the existing
  modeling interceptor registration) to validate access and set/clear `ProjectCodeContext`.
- Use `GET` for all quality list/query endpoints so read/write classification is unambiguous.
- Do not add quality tables to `MODELING_TENANT_TABLES`; background report tasks have no HTTP project
  context. Quality DAO queries explicitly filter `project_code`.
- The published-table paginated join query must be tested on H2 with `ProjectCodeContext` and verified
  against MySQL/PostgreSQL SQL; if tenant rewriting on a joined/aliased query is unreliable, adjust the
  query/DAO implementation rather than disabling isolation.

### R6 (Medium) — Hidden workflow deletion ownership and history impact

**Evidence**

- `WorkflowDefinitionServiceImpl.deleteWorkflowDefinitionByCode` requires the caller to be the
  workflow creator or system admin in addition to project write permission.
- It also deletes workflow instances, task instances, and alerts associated with that workflow
  definition, and requires the schedule to be offline (or offline-able through workflow offline).

**Resolution**

- Document that hidden monitor workflows inherit this ownership constraint, matching DataSync.
- Monitor deletion deletes the hidden workflow (and its ops instances/alerts) via the existing service,
  while quality execution/rule execution tables remain as independent historical evidence.
- Existing user workflows that embed a frozen `DATA_QUALITY` node snapshot continue to execute even if
  the monitor row is deleted; report payloads carry target/monitor snapshot metadata and the report
  service skips monitor projection update if the monitor no longer exists.
- Future improvement may relax workflow deletion for project admins, but it is out of scope for Phase 1.

### R7 (Medium) — Alert propagation path verification

**Evidence**

- `WorkflowManualTrigger` sets `warningType`/`warningGroupId` on `WorkflowInstance` from the trigger
  request; `WorkflowScheduleTrigger` sets them from the schedule.
- `WorkflowAlertManager` decides alerts from the workflow instance warning fields and alert group.
- DataSync already validates `warningGroupId` and alert channels before saving.

**Resolution**

- Manual run passes monitor warning settings in `WorkflowTriggerRequest`.
- Schedule rows store warning settings; enable/schedule sync uses them.
- Validate alert group/channel existence using the same `AlertDao`/`AlertGroupDao` approach as
  `DataSyncDefinitionServiceImpl`; reject invalid group when warning type is not `NONE`.

### R8 (Medium) — SQL safety, identifier quoting, placeholders, timeouts, cancel

**Evidence**

- `v0.1.0` compiled SQL using datasource catalog SQL templates; current `DataSourceCatalog` has no such
  template API.
- `SqlTask` uses `prepareParamsMap` for placeholders; `CuringParamsServiceImpl` merges command params
  (start params) into `prepareParamsMap`, enabling `qualityExecutionNo` handoff.
- `DataQualityTask` can be long-running if a datasource is slow; `cancel()` needs active JDBC handles.

**Resolution**

- Implement dialect-aware identifier/table quoting in the plugin based on `DbType`; do not depend on a
  removed catalog template API.
- Reuse existing placeholder/prepare-params conventions; keep `${table}`/`${column}`/`${where}` as
  quality SQL placeholders handled inside the compiler and avoid new template systems.
- Add bounded JDBC query timeout (`queryTimeoutSeconds`, default e.g. 300) and best-effort cancel by
  closing/canceling active statement/connection.
- Ensure logs do not contain connection params/credentials.

### R9 (Medium) — API style alignment with `AGENTS.md`

**Evidence**

- `AGENTS.md` requires simple parameters with `@RequestParam`/`@PathVariable`, complex DTOs only for
  nested requests, `pageNo`/`pageSize` validation, `PageInfo<T>`, `Result<T>`, no unnecessary VOs.

**Resolution**

- Quality list/paging endpoints are `GET` with query params; only monitor create/update and template
  complex payloads use `@RequestBody` DTOs.
- Controller extends `BaseController`, uses `checkPageParams`, `Result<T>`, `PageInfo<T>`, and returns
  existing shapes/`Map` where simple.

### R10 (Low) — Legacy enums and schema portability

**Evidence**

- `yak-ops-task-api/.../enums/dp/*` are leftover DolphinScheduler enums with different semantics.
- Modeling tables use MySQL/PostgreSQL/H2 SQL files; `DaoConfiguration` tenant interceptor is
  modeling-specific.

**Resolution**

- Define new quality enums in `yak-ops-common` with explicit string codes; keep legacy `enums/dp`
  untouched to avoid breaking existing tests/constants.
- Maintain all three SQL dialects and follow existing H2 syntax conventions; add H2 integration tests
  for new tables and joins.

### R11 (Low) — Frontend integration points and constraints

**Evidence**

- Workflow node selector loads registered task types from `/task-plugins/types` and filters with
  `isVisibleWorkflowTaskType`; adding the plugin plus `task-type-config.yaml` entry makes it visible.
- `task-editor.tsx` dispatches by task type; `TaskTypeBadgeIcon` maps icons.
- `SpaFallbackFilter` maintains a fixed SPA route prefix list; `AppRouter` has
  `AUTHENTICATED_PATHS`; `FRONTEND_RULES.md` requires service/app boundaries and Yak UI/Tailwind tokens.

**Resolution**

- Add dedicated `DATA_QUALITY` editor and badge; add `/data-quality` to SPA fallback, router protected
  paths, navigation, document titles, and product menu.
- Keep API adaptation in `service/data-quality`, page state/query in `app/data-quality`, URL-owned
  filters/pagination, Yak UI components, and no deep cross-feature imports.

---

## 2. Remaining Open Questions

1. **Custom template library scope**: keep in Phase 3 or include custom templates/folders in Phase 1?
   Default: Phase 3; Phase 1/2 provide built-in rule types and per-rule custom SQL.
2. **Workflow deletion ownership**: keep DataSync-consistent creator/admin restriction or extend
   deletion to project admins in a separate change? Default: keep existing behavior for now.
3. **Monitor edit UX**: require explicit disable before editing (recommended and documented) vs
   implement automatic offline→update→re-online compensation. Default: explicit disable.
4. **Quartz cron field count / time zone defaults** in the quality schedule editor: reuse existing
   schedule UI/validation defaults; confirm desired default timezone (project/session/system).
5. **Published metadata refresh policy**: whether republishing a dimension table should automatically
   flag monitors as stale (recommended) or block monitor runs until refreshed. Default: flag stale in
   UI via `publish_id` comparison; runs continue with snapshot target.

---

## 3. Review Checks Performed Against Code

- `WorkflowDefinitionServiceImpl` create/update/online/offline/delete methods and validation.
- `DataSyncDefinitionServiceImpl` hidden task/workflow creation, revision/online/publish lifecycle,
  `findWorkflow`, `ensureStopped`, alert validation.
- `SchedulerServiceImpl` schedule insert/update/online/offline, `ScheduleParam`, `CronUtils`.
- `WorkflowManualTrigger` / `WorkflowScheduleTrigger` / `WorkflowAlertManager` warning propagation.
- `TaskPluginManager`, `TaskDatasourcePermissionChecker`, `TaskExecutionContextFactory`,
  `TaskExecutionContextBuilder`, `CuringParamsServiceImpl` prepare-params flow.
- `SqlTask` / `DataSourceClientProvider` / `DataSourceProcessor` connection and execution patterns.
- `DataSync` Worker/Master RPC report classes and `DataSyncExecutionReportService`.
- `DaoConfiguration` tenant interceptor and `ModelingProjectAccessInterceptor`/`AppConfiguration`.
- Modeling publish entities/services: `DimensionTablePO`, `DimensionTableFieldPO`,
  `DimensionDorisPublishPO`, `DimensionDorisServiceImpl`/`DimensionModelingServiceImpl`.
- Frontend: `AppRouter`, `navigation.ts`, `document-title.ts`, `SpaFallbackFilter`,
  `task-editor.tsx`, node selector task-type loading, `TaskTypeBadgeIcon`, `HttpUtils`.