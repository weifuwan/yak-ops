import { toBackendType } from "../datasource/adapter.ts";
import type {
  DataSyncPipelineDefinition,
  DataSyncOfflinePipelineDefinition,
  DataSyncParameters,
  DataSyncSchemaChangeBehavior,
  DataSyncSchemaChangeEvent,
  DataSyncScope,
  DataSyncStep,
  DataSyncType,
} from "./types";

export type PipelineDefinition = DataSyncPipelineDefinition;

export function isJdbcSourceDefinition(
  definition: PipelineDefinition,
): boolean {
  return definition.source.type === "jdbc";
}

export function isOfflinePipelineDefinition(
  definition: PipelineDefinition,
): definition is PipelineDefinition & DataSyncOfflinePipelineDefinition {
  return isJdbcSourceDefinition(definition)
    && definition.pipeline["execution.runtime-mode"] === "BATCH";
}

/** Removes CDC-only settings from legacy JDBC task definitions. */
export function normalizePipelineDefinition(
  definition: PipelineDefinition,
): PipelineDefinition {
  const next = structuredClone(definition);
  if (isJdbcSourceDefinition(next)) {
    delete next.pipeline["schema.change.behavior"];
    delete next.sink["exclude.schema.changes"];
  }
  return next;
}

export type PipelineEndpoint = "source" | "sink";
export type PipelineStartupMode = "initial" | "snapshot" | "latest-offset";

export type PipelineSourceConnector = "mysql" | "postgres" | "oceanbase" | "jdbc";
export type PipelineSinkConnector = "jdbc" | "doris";

const SOURCE_CONNECTORS: Readonly<Record<string, PipelineSourceConnector>> = {
  MYSQL: "mysql",
  POSTGRESQL: "postgres",
  OCEANBASE: "oceanbase",
};

const SINK_CONNECTORS: Readonly<Record<string, PipelineSinkConnector>> = {
  DORIS: "doris",
};

export function sourceConnectorForDataSourceType(dbType?: string): PipelineSourceConnector {
  return SOURCE_CONNECTORS[toBackendType(dbType ?? "")] ?? "jdbc";
}

export function sinkConnectorForDataSourceType(dbType?: string): PipelineSinkConnector {
  return SINK_CONNECTORS[toBackendType(dbType ?? "")] ?? "jdbc";
}

export function setPipelineSinkConnector(
  definition: PipelineDefinition,
  connector: PipelineSinkConnector,
): PipelineDefinition {
  const next = structuredClone(definition);
  next.sink.type = connector;
  return next;
}

export interface PipelineTable {
  database: string;
  schema?: string;
  table: string;
}

export interface PipelineTableMapping {
  source: PipelineTable;
  target: PipelineTable;
}

export type PipelineTransformKey = "projection" | "filter" | "primary-keys";


const TABLE_PATH = /^[A-Za-z0-9_$-]+(?:\.[A-Za-z0-9_$-]+){1,2}$/;
const SINK_TABLE_PATH = /^[A-Za-z0-9_$-]+(?:\.[A-Za-z0-9_$-]+){1,2}$/;
const DATABASE_NAME = /^[A-Za-z0-9_$-]+$/;
const DATABASE_PATTERN = /^([A-Za-z0-9_$-]+)\.\\\.\*$/;
const DATABASE_SINK_PATTERN = /^([A-Za-z0-9_$-]+)\.<>$/;

export const SCHEMA_CHANGE_BEHAVIORS: readonly DataSyncSchemaChangeBehavior[] = [
  "ignore",
  "lenient",
  "try_evolve",
  "evolve",
  "exception",
];

export const SCHEMA_CHANGE_EVENTS: readonly DataSyncSchemaChangeEvent[] = [
  "create.table",
  "add.column",
  "alter.column.type",
  "rename.column",
  "drop.column",
  "truncate.table",
  "drop.table",
  "alter.table.comment",
];

const CREDENTIAL_KEYS = new Set([
  "password",
  "passwd",
  "token",
  "secret",
  "secretkey",
  "accesskey",
  "apikey",
  "privatekey",
  "credentials",
]);

function object(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

function tablePath(value: PipelineTable): string {
  const path = [value.database, value.schema, value.table].filter(Boolean).join(".");
  if (!TABLE_PATH.test(path)) {
    throw new Error("表名必须是 database.table 或 database.schema.table");
  }
  return path;
}

function parseTablePath(value: unknown): PipelineTable | undefined {
  if (typeof value !== "string" || !TABLE_PATH.test(value)) return undefined;
  const parts = value.split(".");
  return parts.length === 3
    ? { database: parts[0], schema: parts[1], table: parts[2] }
    : { database: parts[0], table: parts[1] };
}

export function postgresDatabaseSchema(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  return /^[A-Za-z0-9_$-]+\.([A-Za-z0-9_-]+)\.\\\.\*$/.exec(value)?.[1];
}

function parsePostgresDatabasePattern(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  if (postgresDatabaseSchema(value)) return value.split(".")[0];
  const separator = value.indexOf(".");
  if (separator <= 0 || value.slice(separator + 1) !== "\\.*.\\.*") return undefined;
  const database = value.slice(0, separator);
  return DATABASE_NAME.test(database) ? database : undefined;
}

function parsePostgresDatabaseRouteSource(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const separator = value.indexOf(".");
  if (separator <= 0 || value.slice(separator + 1) !== "(.*).(.*)") return undefined;
  const database = value.slice(0, separator);
  return DATABASE_NAME.test(database) ? database : undefined;
}

function parsePostgresDatabaseSinkPattern(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const preservedSchema = /^([A-Za-z0-9_$-]+)\.\$1\.\$2$/.exec(value);
  const encodedSchema = /^([A-Za-z0-9_$-]+)_\$1\.\$2$/.exec(value);
  return preservedSchema?.[1] || encodedSchema?.[1];
}

function isPostgresDataSourceType(value?: string): boolean {
  return toBackendType(value ?? "") === "POSTGRESQL";
}

function sourceTablePathForConnector(value: string, connector: string): boolean {
  const parts = value.split(".");
  if (connector === "postgres") return parts.length === 3 && TABLE_PATH.test(value);
  if (connector === "mysql" || connector === "oceanbase") return parts.length === 2 && TABLE_PATH.test(value);
  return (parts.length === 2 || parts.length === 3) && TABLE_PATH.test(value);
}

function databaseTablePattern(database: string): string {
  if (!DATABASE_NAME.test(database)) throw new Error("数据库名称无效");
  return database + ".\\.*";
}

function parseDatabasePattern(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  return DATABASE_PATTERN.exec(value)?.[1];
}

function parseDatabaseSinkPattern(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  return DATABASE_SINK_PATTERN.exec(value)?.[1];
}

export function pipelineDatabaseRoute(
  definition: PipelineDefinition,
): { sourceDatabase: string; targetDatabase: string; schemaAware?: boolean } | undefined {
  if (sourcePaths(definition).length !== 1 || definition.route.length !== 1) return undefined;
  const sourcePattern = sourcePaths(definition)[0];
  const route = definition.route[0];
  const schema = postgresDatabaseSchema(sourcePattern);
  const sourceDatabase = schema ? parsePostgresDatabasePattern(sourcePattern) : parseDatabasePattern(sourcePattern);
  const targetDatabase = parseDatabaseSinkPattern(route["sink-table"]);
  if (
    sourceDatabase &&
    route["source-table"] === sourcePattern &&
    route["replace-symbol"] === "<>" &&
    targetDatabase
  ) {
    return { sourceDatabase, targetDatabase };
  }

  const postgresSourceDatabase = parsePostgresDatabasePattern(sourcePattern);
  const postgresRouteDatabase = parsePostgresDatabaseRouteSource(route["source-table"]);
  const postgresTargetDatabase = parsePostgresDatabaseSinkPattern(route["sink-table"]);
  if (
    !schema && postgresSourceDatabase &&
    postgresRouteDatabase === postgresSourceDatabase &&
    postgresTargetDatabase &&
    route["replace-symbol"] === undefined
  ) {
    return {
      sourceDatabase: postgresSourceDatabase,
      targetDatabase: postgresTargetDatabase,
      schemaAware: true,
    };
  }
  return undefined;
}

function sourcePaths(definition: PipelineDefinition): string[] {
  return definition.source.tables
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean);
}

function startupModeFromSteps(steps: readonly DataSyncStep[]): PipelineStartupMode {
  const full = steps.includes("FULL");
  const incremental = steps.includes("INCREMENTAL");
  if (full && incremental) return "initial";
  if (full) return "snapshot";
  if (incremental) return "latest-offset";
  throw new Error("全量同步和增量同步至少选择一项");
}

export function pipelineSteps(definition: PipelineDefinition): DataSyncStep[] {
  if (definition.source.type === "jdbc") return ["SCHEMA", "FULL"];
  const mode = definition.source["scan.startup.mode"];
  if (mode === "snapshot") return ["SCHEMA", "FULL"];
  if (mode === "latest-offset") return ["SCHEMA", "INCREMENTAL"];
  if (mode === "initial") return ["SCHEMA", "FULL", "INCREMENTAL"];
  throw new Error("不支持的 CDC 启动模式");
}

export function pipelineSyncType(definition: PipelineDefinition): DataSyncType {
  return definition.pipeline["execution.runtime-mode"] === "STREAMING"
    ? "REALTIME"
    : "OFFLINE";
}

export function pipelineScope(definition: PipelineDefinition, explicitScope?: DataSyncScope): DataSyncScope {
  if (explicitScope) return explicitScope;
  const paths = sourcePaths(definition);
  if (paths.length === 1 &&
      (parseDatabasePattern(paths[0]) || parsePostgresDatabasePattern(paths[0]))) return "DATABASE";
  return paths.length <= 1 ? "SINGLE_TABLE" : "MULTI_TABLE";
}

export function setPipelineSteps(
  definition: PipelineDefinition,
  steps: readonly DataSyncStep[],
  sourceConnector?: PipelineSourceConnector,
): PipelineDefinition {
  const next = structuredClone(definition);
  const connector = sourceConnector || next.source.type;
  if (connector === "jdbc") {
    if (!steps.includes("FULL") || steps.includes("INCREMENTAL")) {
      throw new Error("JDBC Source V1 仅支持全量离线同步");
    }
    next.source.type = "jdbc";
    delete next.source["tables.exclude"];
    delete next.source["scan.startup.mode"];
    next.pipeline["execution.runtime-mode"] = "BATCH";
    delete next.pipeline["schema.change.behavior"];
    delete next.sink["exclude.schema.changes"];
    return withDefaultCheckpointConfig(next);
  }
  const startupMode = startupModeFromSteps(steps);
  if (connector !== "mysql" && connector !== "postgres" && connector !== "oceanbase") {
    throw new Error("不支持的实时 Source Connector");
  }
  next.source.type = connector;
  next.source["scan.startup.mode"] = startupMode;
  next.pipeline["execution.runtime-mode"] =
    startupMode === "snapshot" ? "BATCH" : "STREAMING";
  return withDefaultCheckpointConfig(next);
}

export function sourceTables(definition: PipelineDefinition): PipelineTable[] {
  return sourcePaths(definition)
    .map(parseTablePath)
    .filter((value): value is PipelineTable => Boolean(value));
}

export function pipelineTableMappings(
  definition: PipelineDefinition,
): PipelineTableMapping[] {
  return definition.route.flatMap((route) => {
    const source = parseTablePath(route["source-table"]);
    const target = parseTablePath(route["sink-table"]);
    return source && target ? [{ source, target }] : [];
  });
}

export function sourceTable(definition: PipelineDefinition): PipelineTable | undefined {
  return sourceTables(definition)[0];
}

export function sinkTable(definition: PipelineDefinition): PipelineTable | undefined {
  return pipelineTableMappings(definition)[0]?.target;
}

export function targetTableName(
  definition: PipelineDefinition,
  source: PipelineTable,
): string {
  const sourcePath = tablePath(source);
  const route = definition.route.find((item) => item["source-table"] === sourcePath);
  const target = parseTablePath(route?.["sink-table"]);
  return target?.table || "";
}

export function transformValue(
  definition: PipelineDefinition,
  source: PipelineTable,
  key: PipelineTransformKey,
): string {
  const sourcePath = tablePath(source);
  const transform = definition.transform?.find(
    (item) => item["source-table"] === sourcePath,
  );
  const value = transform?.[key];
  return typeof value === "string" ? value : "";
}

export function setPipelineTransformValue(
  definition: PipelineDefinition,
  source: PipelineTable,
  key: PipelineTransformKey,
  value: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  const sourcePath = tablePath(source);
  const transforms = next.transform || [];
  let transform = transforms.find((item) => item["source-table"] === sourcePath);
  const hasValue = Boolean(value.trim());

  if (hasValue) {
    if (!transform) {
      transform = { "source-table": sourcePath };
      transforms.push(transform);
    }
    transform[key] = value;
  } else if (transform) {
    delete transform[key];
  }

  next.transform = transforms.filter((item) =>
    Object.keys(item).some((itemKey) => itemKey !== "source-table"),
  );
  if (!next.transform.length) delete next.transform;
  return next;
}

function chunkKeyColumns(definition: PipelineDefinition): Map<string, string> {
  const value = definition.source["scan.incremental.snapshot.chunk.key-column"];
  const result = new Map<string, string>();
  if (typeof value !== "string") return result;

  for (const item of value.split(";")) {
    const entry = item.trim();
    if (!entry) continue;
    const separator = entry.lastIndexOf(":");
    if (separator <= 0 || separator === entry.length - 1) continue;
    result.set(entry.slice(0, separator), entry.slice(separator + 1));
  }
  return result;
}

export function chunkKeyColumn(
  definition: PipelineDefinition,
  source: PipelineTable,
): string {
  return chunkKeyColumns(definition).get(tablePath(source)) || "";
}

export function setPipelineChunkKeyColumn(
  definition: PipelineDefinition,
  source: PipelineTable,
  column: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  const values = chunkKeyColumns(next);
  const sourcePath = tablePath(source);
  const nextColumn = column.trim();

  if (nextColumn) values.set(sourcePath, nextColumn);
  else values.delete(sourcePath);

  if (values.size) {
    next.source["scan.incremental.snapshot.chunk.key-column"] =
      Array.from(values, ([table, key]) => table + ":" + key).join(";");
  } else {
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
  }
  return next;
}

const DEFAULT_CHECKPOINT_CONFIG: Record<string, unknown> = {
  "execution.checkpointing.interval": "30s",
  "execution.checkpointing.num-retained": 3,
  "execution.checkpointing.externalized-checkpoint-retention": "RETAIN_ON_CANCELLATION",
  "execution.checkpointing.storage": "filesystem",
  "restart-strategy.type": "fixed-delay",
  "restart-strategy.fixed-delay.attempts": 3,
  "restart-strategy.fixed-delay.delay": "10s",
};

function withDefaultCheckpointConfig(definition: PipelineDefinition): PipelineDefinition {
  const configured = definition.pipeline["flink-conf"];
  if (configured !== undefined && configured !== null && !object(configured)) {
    throw new Error("pipeline.flink-conf 必须是对象");
  }

  if (definition.pipeline["execution.runtime-mode"] !== "STREAMING") {
    const flinkConf = object(configured) ? { ...configured } : {};
    for (const key of Object.keys(flinkConf)) {
      if (
        key.startsWith("execution.checkpointing.") ||
        key.startsWith("restart-strategy.") ||
        key === "state.checkpoints.dir"
      ) {
        delete flinkConf[key];
      }
    }
    if (Object.keys(flinkConf).length > 0) {
      definition.pipeline["flink-conf"] = flinkConf;
    } else {
      delete definition.pipeline["flink-conf"];
    }
    return definition;
  }

  const flinkConf = {
    ...DEFAULT_CHECKPOINT_CONFIG,
    ...(object(configured) ? configured : {}),
  };
  const retainedCheckpoints = Number(
    flinkConf["execution.checkpointing.num-retained"],
  );
  if (Number.isInteger(retainedCheckpoints) && retainedCheckpoints < 3) {
    flinkConf["execution.checkpointing.num-retained"] = 3;
  }
  definition.pipeline["flink-conf"] = flinkConf;
  return definition;
}

export function createPipelineDefinition(
  steps: readonly DataSyncStep[] = ["SCHEMA", "FULL", "INCREMENTAL"],
  sourceConnector?: PipelineSourceConnector,
): PipelineDefinition {
  const connector = sourceConnector || (steps.includes("INCREMENTAL") ? "mysql" : "jdbc");
  if (connector === "jdbc") {
    if (!steps.includes("FULL") || steps.includes("INCREMENTAL")) {
      throw new Error("JDBC Source V1 仅支持全量离线同步");
    }
    return {
      source: {
        type: "jdbc",
        "datasource-id": "",
        tables: "",
        "scan.fetch-size": 1000,
        "scan.split-size": 100000,
      },
      sink: {
        type: "jdbc",
        "datasource-id": "",
      },
      route: [],
      pipeline: {
        "execution.runtime-mode": "BATCH",
        parallelism: 1,
      },
    };
  }
  const startupMode = startupModeFromSteps(steps);
  return {
    source: {
      type: connector,
      "datasource-id": "",
      tables: "",
      "scan.startup.mode": startupMode,
    },
    sink: {
      type: "jdbc",
      "datasource-id": "",
      "exclude.schema.changes": ["drop.column", "truncate.table", "drop.table"],
    },
    route: [],
    pipeline: {
      "execution.runtime-mode": startupMode === "snapshot" ? "BATCH" : "STREAMING",
      "schema.change.behavior": "evolve",
      parallelism: 1,
      ...(startupMode === "snapshot" ? {} : { "flink-conf": { ...DEFAULT_CHECKPOINT_CONFIG } }),
    },
  };
}

/** Read the exact persisted Pipeline tree, never rebuild it from display fields. */
export function readPipelineDefinition(parameters: unknown): PipelineDefinition {
  if (!object(parameters) || !object(parameters.definition)) {
    throw new Error("缺少 Flink CDC Pipeline definition");
  }
  const definition = normalizePipelineDefinition(
    structuredClone(parameters.definition) as unknown as PipelineDefinition,
  );
  const rawScope = parameters.scope;
  const validScopes = ["SINGLE_TABLE", "MULTI_TABLE", "DATABASE"];
  if (rawScope !== undefined && !validScopes.includes(String(rawScope))) {
    throw new Error("同步范围配置无效");
  }
  withDefaultCheckpointConfig(definition);
  validatePipelineDefinition(definition, rawScope as DataSyncScope | undefined);
  return definition;
}

export function pipelineParameters(
  definition: PipelineDefinition,
  scope: DataSyncScope,
): DataSyncParameters {
  const normalized = normalizePipelineDefinition(definition);
  validatePipelineDefinition(normalized, scope);
  return { scope, definition: normalized };
}

export function setPipelineDatabaseScope(
  definition: PipelineDefinition,
  sourceDatabase: string,
  targetDatabase = "",
  sourceConnector: PipelineSourceConnector = "mysql",
  targetDatabaseType?: string,
  schema = "public",
): PipelineDefinition {
  const next = structuredClone(definition);
  delete next.source["tables.exclude"];
  if (sourceConnector === "postgres" && isPostgresDataSourceType(targetDatabaseType)) {
    next.source.tables = sourceDatabase + ".\\.*.\\.*";
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
    next.route = [{
      "source-table": sourceDatabase + ".(.*).(.*)",
      "sink-table": targetDatabase ? targetDatabase + ".$1.$2" : "",
    }];
  } else {
    const sourcePattern = sourceConnector === "postgres"
      ? sourceDatabase + "." + databaseTablePattern(schema)
      : databaseTablePattern(sourceDatabase);
    if (sourceConnector === "postgres" && !postgresDatabaseSchema(sourcePattern)) {
      throw new Error("PostgreSQL 来源数据库或 Schema 名称无效");
    }
    next.source.tables = sourcePattern;
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
    next.route = [{
      "source-table": sourcePattern,
      "sink-table": targetDatabase ? targetDatabase + ".<>" : "",
      "replace-symbol": "<>",
    }];
  }
  delete next.transform;
  return next;
}

export function databaseExcludedTablePaths(definition: PipelineDefinition): string[] {
  const value = definition.source["tables.exclude"];
  if (typeof value !== "string") return [];
  return Array.from(new Set(value.split(",").map((item) => item.trim()).filter(Boolean)));
}

export function setPipelineDatabaseExcludedTables(
  definition: PipelineDefinition,
  tablePaths: string[],
): PipelineDefinition {
  const next = structuredClone(definition);
  const sourcePatterns = next.source.tables.split(",").map((item) => item.trim()).filter(Boolean);
  const sourceDatabase = sourcePatterns.length === 1
    ? (next.source.type === "postgres"
        ? parsePostgresDatabasePattern(sourcePatterns[0])
        : next.source.type === "mysql" || next.source.type === "oceanbase"
          ? parseDatabasePattern(sourcePatterns[0])
          : undefined)
    : undefined;
  if (!sourceDatabase) {
    throw new Error("排除表仅支持 MySQL / PostgreSQL / OceanBase 实时整库同步");
  }

  const paths = Array.from(new Set(tablePaths.map((item) => item.trim()).filter(Boolean)));
  const schema = postgresDatabaseSchema(sourcePatterns[0]);
  if (paths.some((path) =>
    !sourceTablePathForConnector(path, String(next.source.type)) ||
    path.split(".")[0] !== sourceDatabase ||
    (schema && path.split(".")[1] !== schema)
  )) {
    throw new Error("排除表必须属于当前来源数据库及所选 Schema");
  }

  if (paths.length) {
    next.source["tables.exclude"] = paths.join(",");
  } else {
    delete next.source["tables.exclude"];
  }
  return next;
}

export function setPipelineDatabaseTables(
  definition: PipelineDefinition,
  tables: PipelineTable[],
  targetDatabase = "",
  targetDatabaseType?: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  delete next.source["tables.exclude"];
  const existingRoutes = new Map(
    next.route.map((route) => [String(route["source-table"] || ""), route]),
  );
  const paths = Array.from(new Set(tables.map(tablePath)));
  next.source.tables = paths.join(",");
  next.route = paths.map((path) => {
    const source = parseTablePath(path)!;
    const existing = existingRoutes.get(path);
    const target = existing ? parseTablePath(existing["sink-table"]) : undefined;
    const targetTable = target?.table || source.table;
    const targetPath = targetDatabase && targetTable
      ? source.schema && isPostgresDataSourceType(targetDatabaseType)
        ? targetDatabase + "." + source.schema + "." + targetTable
        : targetDatabase + "." + targetTable
      : "";
    return { "source-table": path, "sink-table": targetPath };
  });
  delete next.source["scan.incremental.snapshot.chunk.key-column"];
  delete next.transform;
  return next;
}

export function setPipelineDatasource(
  definition: PipelineDefinition,
  side: PipelineEndpoint,
  id: string,
  sinkConnector?: PipelineSinkConnector,
  sourceConnector?: PipelineSourceConnector,
): PipelineDefinition {
  const next = structuredClone(definition);
  if (side === "source") {
    next.source["datasource-id"] = id;
    delete next.source["tables.exclude"];
    if (sourceConnector) next.source.type = sourceConnector;
    next.source.tables = "";
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
    next.route = [];
    delete next.transform;
  } else {
    next.sink["datasource-id"] = id;
    if (sinkConnector) {
      next.sink.type = sinkConnector;
    }
    next.route = next.route.map((route) => ({ ...route, "sink-table": "" }));
  }
  return next;
}

export function setPipelineSourceTable(
  definition: PipelineDefinition,
  table: PipelineTable,
): PipelineDefinition {
  const next = structuredClone(definition);
  const path = tablePath(table);
  next.source.tables = path;
  delete next.source["tables.exclude"];
  delete next.source["scan.incremental.snapshot.chunk.key-column"];
  next.route = [{ "source-table": path, "sink-table": "" }];
  delete next.transform;
  return next;
}

export function addPipelineSourceTables(
  definition: PipelineDefinition,
  tables: PipelineTable[],
  targetDatabase = "",
  targetDatabaseType?: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  const existingRoutes = new Map(
    next.route.map((route) => [String(route["source-table"] || ""), route]),
  );
  const paths = Array.from(new Set([
    ...sourcePaths(next),
    ...tables.map(tablePath),
  ]));

  next.source.tables = paths.join(",");
  delete next.source["tables.exclude"];
  next.route = paths.map((path) => {
    const existing = existingRoutes.get(path);
    if (existing) return existing;
    const source = parseTablePath(path)!;
    const targetPath = targetDatabase
      ? source.schema && isPostgresDataSourceType(targetDatabaseType)
        ? targetDatabase + "." + source.schema + "." + source.table
        : targetDatabase + "." + source.table
      : "";
    return { "source-table": path, "sink-table": targetPath };
  });
  return next;
}

export function removePipelineSourceTable(
  definition: PipelineDefinition,
  source: PipelineTable,
): PipelineDefinition {
  const next = structuredClone(definition);
  const path = tablePath(source);
  delete next.source["tables.exclude"];
  next.route = next.route.filter((route) => route["source-table"] !== path);
  next.source.tables = next.route
    .map((route) => String(route["source-table"] || ""))
    .filter(Boolean)
    .join(",");

  if (next.transform) {
    next.transform = next.transform.filter((item) => item["source-table"] !== path);
    if (!next.transform.length) delete next.transform;
  }

  const chunkKeys = chunkKeyColumns(next);
  chunkKeys.delete(path);
  if (chunkKeys.size) {
    next.source["scan.incremental.snapshot.chunk.key-column"] =
      Array.from(chunkKeys, ([table, key]) => table + ":" + key).join(";");
  } else {
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
  }
  return next;
}

export function setPipelineSinkDatabase(
  definition: PipelineDefinition,
  database: string,
  targetDatabaseType?: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  if (next.source.type === "postgres" && parsePostgresDatabasePattern(next.source.tables)) {
    const schema = postgresDatabaseSchema(next.source.tables);
    const route = next.route[0];
    if (!schema && route?.["sink-table"]?.endsWith("_$1.$2") && !isPostgresDataSourceType(targetDatabaseType)) {
      route["sink-table"] = database + "_$1.$2";
      return next;
    }
    const scoped = setPipelineDatabaseScope(
      next, next.source.tables.split(".")[0], database, "postgres", targetDatabaseType, schema,
    );
    const selected = postgresDatabaseSchema(scoped.source.tables);
    const exclusions = databaseExcludedTablePaths(next).filter(
      (path) => !selected || path.split(".")[1] === selected,
    );
    return setPipelineDatabaseExcludedTables(scoped, exclusions);
  }
  next.route = next.route.map((route) => {
    if (parseDatabasePattern(route["source-table"])) {
      return {
        ...route,
        "sink-table": database ? database + ".<>" : "",
        "replace-symbol": "<>",
      };
    }
    const source = parseTablePath(route["source-table"]);
    const currentTarget = parseTablePath(route["sink-table"]);
    const table = currentTarget?.table || source?.table || "";
    const postgresTarget = isPostgresDataSourceType(targetDatabaseType);
    const targetPath = source?.schema && postgresTarget
      ? database + "." + source.schema + "." + table
      : database + "." + table;
    return {
      ...route,
      "sink-table": database && table ? targetPath : "",
    };
  });
  return next;
}

export function setPipelineTargetTableName(
  definition: PipelineDefinition,
  source: PipelineTable,
  database: string,
  table: string,
  targetDatabaseType?: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  const sourcePath = tablePath(source);
  const route = next.route.find((item) => item["source-table"] === sourcePath);
  if (!route) throw new Error("来源表映射不存在");
  const targetTable = table.trim();
  const postgresTarget = isPostgresDataSourceType(targetDatabaseType);
  route["sink-table"] = database && targetTable
    ? source.schema && postgresTarget
      ? database + "." + source.schema + "." + targetTable
      : database + "." + targetTable
    : "";
  return next;
}

export function setPipelineSinkTable(
  definition: PipelineDefinition,
  table: PipelineTable,
): PipelineDefinition {
  const next = structuredClone(definition);
  if (!next.route.length) throw new Error("请先选择来源表");
  next.route[0]["sink-table"] = tablePath(table);
  return next;
}

function rejectCredentials(value: unknown): void {
  if (Array.isArray(value)) {
    value.forEach(rejectCredentials);
    return;
  }
  if (!object(value)) return;
  for (const [key, child] of Object.entries(value)) {
    if (CREDENTIAL_KEYS.has(key.replace(/[_-]/g, "").toLowerCase())) {
      throw new Error("请引用数据源，不允许在 Pipeline 中保存密码或凭据");
    }
    rejectCredentials(child);
  }
}

/** Validates the enabled MySQL / PostgreSQL / OceanBase CDC and bounded JDBC Source profiles. */
export function validatePipelineDefinition(
  definition: unknown,
  explicitScope?: DataSyncScope,
): asserts definition is PipelineDefinition {
  if (!object(definition) || !object(definition.source) ||
      !object(definition.sink) || !object(definition.pipeline) ||
      !Array.isArray(definition.route)) {
    throw new Error("无效的 Pipeline 配置结构");
  }

  rejectCredentials(definition);

  const source = definition.source;
  const sink = definition.sink;
  const pipeline = definition.pipeline;

  if (pipeline["execution.runtime-mode"] === "STREAMING") {
    const flinkConf = pipeline["flink-conf"];
    if (!object(flinkConf)) {
      throw new Error("请在高级配置的引擎参数中配置 Checkpoint");
    }
    const checkpointInterval = flinkConf["execution.checkpointing.interval"];
    const normalizedInterval =
      typeof checkpointInterval === "string"
        ? checkpointInterval.trim().replace(/\s+/g, "")
        : "";
    if (
      !normalizedInterval ||
      /^(?:0+(?:\.0+)?)(?:ms|s|m|min|h|d)?$/i.test(normalizedInterval) ||
      /^PT0S$/i.test(normalizedInterval)
    ) {
      throw new Error("Checkpoint 间隔必须是大于 0 的时长，例如 30s");
    }
    const retainedCheckpoints = Number(
      flinkConf["execution.checkpointing.num-retained"],
    );
    if (!Number.isInteger(retainedCheckpoints) || retainedCheckpoints < 3) {
      throw new Error("Checkpoint 保留数量不能小于 3");
    }
    if (
      String(flinkConf["execution.checkpointing.externalized-checkpoint-retention"] || "").toUpperCase() !==
      "RETAIN_ON_CANCELLATION"
    ) {
      throw new Error("Checkpoint 必须配置为取消后保留");
    }
    if (
      String(flinkConf["execution.checkpointing.storage"] || "").toLowerCase() !==
      "filesystem"
    ) {
      throw new Error("Checkpoint 存储必须使用文件系统");
    }
    const checkpointDirectory = flinkConf["execution.checkpointing.dir"];
    if (
      checkpointDirectory !== undefined &&
      typeof checkpointDirectory !== "string"
    ) {
      throw new Error("Checkpoint 目录配置无效");
    }
  }

  const startupMode = source["scan.startup.mode"];
  const runtimeMode = pipeline["execution.runtime-mode"];
  const jdbcSource = source.type === "jdbc";
  const postgresSource = source.type === "postgres";
  const cdcSource = source.type === "mysql" || source.type === "oceanbase" || postgresSource;
  const supportedStartupMode =
    startupMode === "initial" || startupMode === "snapshot" || startupMode === "latest-offset";
  const supportedRuntimeMode = jdbcSource
    ? startupMode === undefined && runtimeMode === "BATCH"
    : (startupMode === "snapshot" && runtimeMode === "BATCH") ||
      ((startupMode === "initial" || startupMode === "latest-offset") &&
        runtimeMode === "STREAMING");
  const supportedSink = sink.type === "jdbc" || sink.type === "doris";
  if ((!cdcSource && !jdbcSource) || !supportedSink ||
      !supportedRuntimeMode || (!jdbcSource && !supportedStartupMode)) {
    throw new Error("MySQL / PostgreSQL / OceanBase CDC 或 JDBC BATCH Source → JDBC / Doris Sink 配置无效");
  }
  if (jdbcSource) {
    for (const key of ["scan.fetch-size", "scan.split-size"] as const) {
      const value = source[key];
      if (value !== undefined &&
          (typeof value !== "number" || !Number.isInteger(value) || value < 1)) {
        throw new Error(key + " 必须是正整数");
      }
    }
  }

  for (const endpoint of [source, sink]) {
    const id = endpoint["datasource-id"];
    if (typeof id !== "string" || !/^[1-9]\d*$/.test(id) ||
        !Number.isSafeInteger(Number(id)) || Number(id) > 2147483647) {
      throw new Error("请选择有效的数据源");
    }
  }

  if (typeof source.tables !== "string") {
    throw new Error("请选择有效的来源表");
  }
  const tables = source.tables.split(",").map((item) => item.trim()).filter(Boolean);
  const sourceSet = new Set(tables);
  const postgresDatabasePattern = Boolean(
    postgresSource && tables.length === 1 && parsePostgresDatabasePattern(tables[0]),
  );
  const databasePattern = tables.length === 1
    ? (postgresSource
        ? parsePostgresDatabasePattern(tables[0])
        : parseDatabasePattern(tables[0]))
    : undefined;
  if (explicitScope) {
    const scopeMatches = explicitScope === "DATABASE"
      ? (jdbcSource ? !databasePattern && tables.length > 0 : Boolean(databasePattern))
      : explicitScope === "MULTI_TABLE"
        ? !databasePattern && tables.length >= 2
        : !databasePattern && tables.length === 1;
    if (!scopeMatches) {
      throw new Error("同步范围与来源表清单不一致");
    }
  }
  if (jdbcSource && databasePattern) {
    throw new Error("JDBC Source V1 需要明确选择来源表，暂不支持整库模式");
  }
  const schema = postgresSource ? postgresDatabaseSchema(tables[0]) : undefined;
  const excludedTablesValue = source["tables.exclude"];
  if (excludedTablesValue !== undefined) {
    if (jdbcSource || !databasePattern) {
      throw new Error("排除表仅支持 MySQL / PostgreSQL / OceanBase 实时整库同步");
    }
    if (typeof excludedTablesValue !== "string" || !excludedTablesValue.trim()) {
      throw new Error("排除表配置无效");
    }
    const excludedTables = excludedTablesValue.split(",").map((item) => item.trim());
    if (
      excludedTables.some((item) =>
        !item ||
        !sourceTablePathForConnector(item, String(source.type)) ||
          item.split(".")[0] !== databasePattern ||
          (schema && item.split(".")[1] !== schema)
      ) ||
      new Set(excludedTables).size !== excludedTables.length
    ) {
      throw new Error("排除表必须是当前来源数据库中不重复的表");
    }
  }
  if (databasePattern) {
    if (definition.route.length !== 1) {
      throw new Error("整库同步必须配置一条整库路由");
    }
    const route = definition.route[0];
    const schemaPreservingSink = typeof route?.["sink-table"] === "string"
      && /^[A-Za-z0-9_$-]+\.\$1\.\$2$/.test(route["sink-table"]);
    const validDatabaseRoute = postgresDatabasePattern && !schema
      ? object(route) &&
        parsePostgresDatabaseRouteSource(route["source-table"]) === databasePattern &&
        Boolean(parsePostgresDatabaseSinkPattern(route["sink-table"])) &&
        (!schemaPreservingSink || sink.type === "jdbc") &&
        route["replace-symbol"] === undefined
      : object(route) &&
        route["source-table"] === tables[0] &&
        route["replace-symbol"] === "<>" &&
        Boolean(parseDatabaseSinkPattern(route["sink-table"]));
    if (!validDatabaseRoute) {
      throw new Error("整库同步路由必须保持源表及 Schema 映射关系");
    }
    if (
      definition.transform !== undefined &&
      (!Array.isArray(definition.transform) || definition.transform.length > 0)
    ) {
      throw new Error("整库同步暂不支持表级 Transform");
    }
    if (source["scan.incremental.snapshot.chunk.key-column"] !== undefined) {
      throw new Error("整库同步暂不支持表级快照切分列");
    }
  } else {
    if (!tables.length || tables.some((item) =>
          !sourceTablePathForConnector(item, String(source.type))) ||
        new Set(tables).size !== tables.length) {
      throw new Error("请选择有效且不重复的来源表");
    }

    if (definition.route.length !== tables.length) {
      throw new Error("每张来源表都必须配置一条目标表映射");
    }

    const routedSources = new Set<string>();
    const routedTargets = new Set<string>();
    for (const route of definition.route) {
      if (!object(route)) throw new Error("无效的目标表映射");

      const routeSource = route["source-table"];
      const routeTarget = route["sink-table"];
      if (typeof routeSource !== "string" ||
          !sourceTablePathForConnector(routeSource, String(source.type)) ||
          !sourceSet.has(routeSource) || routedSources.has(routeSource)) {
        throw new Error("来源表映射必须与已选来源表一一对应");
      }
      if (
        typeof routeTarget !== "string"
        || !SINK_TABLE_PATH.test(routeTarget)
        || (definition.sink.type !== "jdbc" && routeTarget.split(".").length !== 2)
      ) {
        throw new Error("请配置有效的目标表映射（database.table 或 database.schema.table）");
      }
      if (routedTargets.has(routeTarget)) {
        throw new Error("不同来源表不能映射到同一目标表");
      }
      routedSources.add(routeSource);
      routedTargets.add(routeTarget);
    }

    if (routedSources.size !== sourceSet.size) {
      throw new Error("每张来源表都必须配置一条目标表映射");
    }
  }

  const excludedSchemaChanges = sink["exclude.schema.changes"];
  if (!jdbcSource && excludedSchemaChanges !== undefined &&
      (!Array.isArray(excludedSchemaChanges) ||
       excludedSchemaChanges.some((event) =>
         typeof event !== "string" ||
         !SCHEMA_CHANGE_EVENTS.includes(event as DataSyncSchemaChangeEvent)))) {
    throw new Error("包含不支持的 Schema 变更类型");
  }

  if (definition.transform !== undefined) {
    if (!Array.isArray(definition.transform)) {
      throw new Error("Transform 配置无效");
    }
    const transformedSources = new Set<string>();
    for (const transform of definition.transform) {
      if (!object(transform)) throw new Error("Transform 配置无效");
      const transformSource = transform["source-table"];
      if (typeof transformSource !== "string" ||
          !sourceSet.has(transformSource) ||
          transformedSources.has(transformSource)) {
        throw new Error("Transform 必须与来源表一一对应");
      }
      transformedSources.add(transformSource);

      for (const key of Object.keys(transform)) {
        if (!["source-table", "projection", "filter", "primary-keys"].includes(key)) {
          throw new Error("包含当前页面不支持的 Transform 配置");
        }
        if (key !== "source-table" &&
            (typeof transform[key] !== "string" || !String(transform[key]).trim())) {
          throw new Error("Transform 参数不能为空");
        }
      }
    }
  }

  const chunkKey = source["scan.incremental.snapshot.chunk.key-column"];
  if (jdbcSource && chunkKey !== undefined) {
    throw new Error("快照切分列是 MySQL / OceanBase CDC 专用配置，JDBC Source 使用自动主键分片");
  }
  if (chunkKey !== undefined) {
    if (typeof chunkKey !== "string" || !chunkKey.trim()) {
      throw new Error("快照切分列配置无效");
    }
    const configuredTables = new Set<string>();
    for (const item of chunkKey.split(";").map((entry) => entry.trim()).filter(Boolean)) {
      const separator = item.lastIndexOf(":");
      const sourcePath = separator > 0 ? item.slice(0, separator) : "";
      const column = separator > 0 ? item.slice(separator + 1) : "";
      if (!sourceSet.has(sourcePath) || !column || configuredTables.has(sourcePath)) {
        throw new Error("快照切分列必须与已选来源表对应");
      }
      configuredTables.add(sourcePath);
    }
  }

  const change = pipeline["schema.change.behavior"];
  if (!jdbcSource && change !== undefined &&
      (typeof change !== "string" ||
       !SCHEMA_CHANGE_BEHAVIORS.includes(change as DataSyncSchemaChangeBehavior))) {
    throw new Error("不支持的 Schema 变更策略");
  }

  const parallelism = pipeline.parallelism;
  if (parallelism !== undefined &&
      ((typeof parallelism !== "number" && typeof parallelism !== "string") ||
       !/^\d+$/.test(String(parallelism)) ||
       Number(parallelism) < 1 || Number(parallelism) > 128)) {
    throw new Error("并行度必须在 1 到 128 之间");
  }

  if (pipeline["local-time-zone"] !== undefined &&
      typeof pipeline["local-time-zone"] !== "string") {
    throw new Error("运行时区必须是字符串");
  }
}

/** API payloads are built directly from the same persisted Pipeline tree. */
export function createTaskRequest(
  name: string,
  remark: string,
  definition: PipelineDefinition,
  scope: DataSyncScope,
) {
  return { name, remark, parameters: pipelineParameters(definition, scope) };
}

export function updateTaskRequest(
  name: string,
  remark: string,
  definition: PipelineDefinition,
  scope: DataSyncScope,
  expectedRevision: number,
  parametersChanged: boolean,
) {
  return {
    name,
    remark,
    expectedRevision,
    ...(parametersChanged ? { parameters: pipelineParameters(definition, scope) } : {}),
  };
}

export function publishTaskRequest(version: number, expectedRevision: number) {
  return { version, expectedRevision };
}
