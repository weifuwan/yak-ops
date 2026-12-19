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

export function readSyncForm(params: DataSyncParameters): SyncForm {
  if (!params.intent) throw new Error("旧版任务无法无损转换，仅支持只读查看");
  if (params.intent.version !== 2) throw new Error("不支持的同步表单版本");
  return params.intent;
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
