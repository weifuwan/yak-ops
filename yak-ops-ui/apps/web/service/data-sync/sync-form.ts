import type {
  DataSyncParameters,
  DataSyncScope,
  DataSyncStep,
  DataSyncType,
  DataSyncSchemaChangeBehavior,
  DataSyncSchemaChangeEvent,
} from "./types";
import type { SourceConnector } from "./connectors/types";
import type { DirectFieldMapping } from "./field-mapping";
import type { SyncEndpoint } from "./connectors/catalog";
import type { PipelineTable, PipelineTransformKey } from "./pipeline/types";
import * as legacy from "./native-pipeline";

export { endpointNamespace, type SyncEndpoint } from "./connectors/catalog";
export { SCHEMA_CHANGE_BEHAVIORS, SCHEMA_CHANGE_EVENTS } from "./pipeline/validator";
export type { PipelineTable } from "./pipeline/types";

type Endpoint = { type: string; datasourceId: string; options: Record<string, unknown> };
interface TableChoice {
  source: PipelineTable;
  target?: string;
  chunkKey?: string;
  columns?: readonly DirectFieldMapping[];
  projection?: string;
  filter?: string;
  "primary-keys"?: string;
}

export interface SyncForm {
  version: 2;
  mode: DataSyncType;
  strategy: "FULL" | "FULL_INCREMENTAL" | "INCREMENTAL";
  source: Endpoint;
  sink: Endpoint;
  tables: TableChoice[];
  excludeTables: string[];
  schema: { behavior?: DataSyncSchemaChangeBehavior; exclude?: DataSyncSchemaChangeEvent[] };
  execution: { parallelism?: number; timeZone?: string; settings?: Record<string, unknown> };
}

function strategy(steps: readonly DataSyncStep[]): SyncForm["strategy"] {
  if (!steps.includes("INCREMENTAL")) return "FULL";
  if (steps.includes("FULL")) return "FULL_INCREMENTAL";
  return "INCREMENTAL";
}
export function createSyncForm(
  steps: readonly DataSyncStep[],
  source: SourceConnector,
  sink: string,
): SyncForm {
  return {
    version: 2,
    mode: source.mode,
    strategy: strategy(steps),
    source: { type: source.type, datasourceId: "", options: {} },
    sink: { type: sink, datasourceId: "", options: {} },
    tables: [],
    excludeTables: [],
    schema: {},
    execution: {},
  };
}
export function changeSteps(form: SyncForm, steps: readonly DataSyncStep[]): SyncForm {
  return { ...form, strategy: strategy(steps) };
}
export function formSteps(form: SyncForm): DataSyncStep[] {
  const result: DataSyncStep[] = ["SCHEMA"];
  if (form.strategy !== "INCREMENTAL") result.push("FULL");
  if (form.strategy !== "FULL") result.push("INCREMENTAL");
  return result;
}

export function selectDatasource(form: SyncForm, side: "source" | "sink", id: string) {
  const next = structuredClone(form);
  next[side].datasourceId = id;
  if (side === "source") {
    next.tables = [];
    next.excludeTables = [];
  }
  return next;
}

function same(a: PipelineTable, b: PipelineTable) {
  return a.table === b.table && a.database === b.database && (a.schema || "") === (b.schema || "");
}
function choice(form: SyncForm, source: PipelineTable) {
  return form.tables.find((row) => same(row.source, source));
}
function update(form: SyncForm, source: PipelineTable, patch: Partial<TableChoice>) {
  return {
    ...form,
    tables: form.tables.map((row) => (same(row.source, source) ? { ...row, ...patch } : row)),
  };
}
export const sourceTables = (form: SyncForm) => form.tables.map((row) => row.source);
export const selectTable = (form: SyncForm, source: PipelineTable) => ({
  ...form,
  tables: [{ source }],
});
export function replaceTables(form: SyncForm, tables: PipelineTable[]) {
  return { ...form, tables: tables.map((source) => choice(form, source) ?? { source }) };
}
export function addTables(form: SyncForm, tables: PipelineTable[]) {
  return {
    ...form,
    tables: [
      ...form.tables,
      ...tables.filter((source) => !choice(form, source)).map((source) => ({ source })),
    ],
  };
}
export const removeTable = (form: SyncForm, source: PipelineTable) => ({
  ...form,
  tables: form.tables.filter((row) => !same(row.source, source)),
});
export const targetTableName = (form: SyncForm, source: PipelineTable) =>
  choice(form, source)?.target ?? source.table;
export const changeTarget = (
  form: SyncForm,
  source: PipelineTable,
  _sink: SyncEndpoint | undefined,
  target: string,
) => update(form, source, { target });
export const chunkKeyColumn = (form: SyncForm, source: PipelineTable) =>
  choice(form, source)?.chunkKey ?? "";
export const changeChunkKey = (form: SyncForm, source: PipelineTable, chunkKey: string) =>
  update(form, source, { chunkKey });
export const transformValue = (form: SyncForm, source: PipelineTable, key: PipelineTransformKey) =>
  choice(form, source)?.[key] ?? "";
export function changeTransform(
  form: SyncForm,
  source: PipelineTable,
  key: PipelineTransformKey,
  value: string,
) {
  if (key === "projection") return update(form, source, { projection: value, columns: undefined });
  return update(form, source, { [key]: value });
}
export const selectedColumns = (form: SyncForm, source: PipelineTable) =>
  choice(form, source)?.columns;
export const changeColumns = (
  form: SyncForm,
  source: PipelineTable,
  columns: readonly DirectFieldMapping[],
) => update(form, source, { columns, projection: undefined });

function readEngineSettings(value: unknown) {
  if (!value || typeof value !== "object" || Array.isArray(value)) return {};
  const keys: Record<string, string> = {
    "execution.checkpointing.interval": "checkpointInterval",
    "execution.checkpointing.num-retained": "retainedCheckpoints",
    "execution.checkpointing.dir": "checkpointDirectory",
    "restart-strategy.fixed-delay.attempts": "restartAttempts",
    "restart-strategy.fixed-delay.delay": "restartDelay",
    "state.checkpoints.dir": "checkpointDirectory",
  };
  const settings: Record<string, unknown> = {};
  for (const [key, option] of Object.entries(value)) {
    if (keys[key]) settings[keys[key]] = option;
    else if (
      ![
        "execution.checkpointing.storage",
        "execution.checkpointing.externalized-checkpoint-retention",
        "restart-strategy.type",
      ].includes(key)
    )
      throw new Error("旧版自定义引擎参数仅支持只读查看");
  }
  return settings;
}

// Only the legacy read path interprets engine keys. All writes use the business form.
export function readSyncForm(params: DataSyncParameters): SyncForm {
  if (params.intent) {
    if (params.intent.version !== 2) throw new Error("不支持的同步表单版本");
    return params.intent;
  }
  const old = legacy.readPipelineDefinition(params);
  const {
    "datasource-id": sourceId,
    type: sourceType,
    tables,
    "tables.exclude": exclude,
    "scan.startup.mode": startup,
    "scan.incremental.snapshot.chunk.key-column": chunk,
    ...sourceOptions
  } = old.source;
  const {
    "datasource-id": sinkId,
    type: sinkType,
    "exclude.schema.changes": events,
    ...sinkOptions
  } = old.sink;
  const {
    "execution.runtime-mode": runtime,
    "schema.change.behavior": behavior,
    "flink-conf": settings,
    parallelism,
    "local-time-zone": zone,
    ...extra
  } = old.pipeline;
  const scope = legacy.databaseScope(tables);
  if (
    Object.keys(old).some(
      (k) => !["source", "sink", "pipeline", "route", "transform"].includes(k),
    ) ||
    (!scope && legacy.pipelineTableMappings(old).length !== old.route.length) ||
    (scope && !legacy.pipelineDatabaseRoute(old)) ||
    scope?.legacy ||
    Object.keys(extra).length ||
    old.route.some((rule) =>
      Object.keys(rule).some((k) => !["source-table", "sink-table", "replace-symbol"].includes(k)),
    ) ||
    old.transform?.some((rule) =>
      Object.keys(rule).some(
        (k) => !["source-table", "projection", "primary-keys", "filter"].includes(k),
      ),
    )
  )
    throw new Error("旧版自定义规则仅支持只读查看");
  const mode = legacy.isOfflineSourceDefinition(old) ? "OFFLINE" : "REALTIME";
  return {
    version: 2,
    mode,
    strategy: strategy(legacy.pipelineSteps(old)),
    source: { type: sourceType, datasourceId: sourceId, options: sourceOptions },
    sink: { type: sinkType, datasourceId: sinkId, options: sinkOptions },
    schema: { behavior: behavior ?? "lenient", exclude: events ?? [] },
    execution: {
      parallelism: Number(parallelism ?? 1),
      timeZone: zone as string | undefined,
      settings: readEngineSettings(settings),
    },
    excludeTables: legacy.databaseExcludedTablePaths(old).map((path) => path.split(".").pop()!),
    tables: legacy.pipelineTableMappings(old).map(({ source, target }) => ({
      source,
      target: target.table,
      chunkKey: legacy.chunkKeyColumn(old, source),
      projection: legacy.transformValue(old, source, "projection"),
      filter: legacy.transformValue(old, source, "filter"),
      "primary-keys": legacy.transformValue(old, source, "primary-keys"),
    })),
  };
}
export function createTaskRequest(
  name: string,
  remark: string,
  intent: SyncForm,
  scope: DataSyncScope,
) {
  return { name, remark, parameters: { scope, intent } };
}
export function updateTaskRequest(
  name: string,
  remark: string,
  intent: SyncForm,
  scope: DataSyncScope,
  expectedRevision: number,
  changed: boolean,
) {
  return { name, remark, expectedRevision, ...(changed ? { parameters: { scope, intent } } : {}) };
}
export function publishTaskRequest(version: number, expectedRevision: number) {
  return { version, expectedRevision };
}
