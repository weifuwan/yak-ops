import type { SourceConnector } from "../connectors/types";
import { sourceProfile, builtinSink } from "../connectors/registry.ts";
import type { PipelineDefinition, PipelineTable, PipelineTableMapping } from "./types";
import { endpointNamespace, type SyncEndpoint } from "./connector.ts";

export const TABLE_PATH = /^[A-Za-z0-9_$-]+(?:\.[A-Za-z0-9_$-]+){1,2}$/;
const ALL_TABLES = ".\\.*";

export function tablePath(value: PipelineTable): string {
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

export function sourceTablePathForConnector(
  value: string,
  connector: string | SourceConnector,
): boolean {
  const { schema } = typeof connector === "string" ? sourceProfile(connector) : connector;
  return (
    TABLE_PATH.test(value) &&
    (schema === "optional" || value.split(".").length === (schema === "required" ? 3 : 2))
  );
}

export function sourcePaths(definition: PipelineDefinition): string[] {
  return definition.source.tables
    .split(",")
    .map((value) => value.trim())
    .filter(Boolean);
}

export function sourceTables(definition: PipelineDefinition): PipelineTable[] {
  return sourcePaths(definition)
    .map(parseTablePath)
    .filter((value): value is PipelineTable => Boolean(value));
}

export function pipelineTableMappings(definition: PipelineDefinition): PipelineTableMapping[] {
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

export function targetTableName(definition: PipelineDefinition, source: PipelineTable): string {
  const sourcePath = tablePath(source);
  const route = definition.route.find((item) => item["source-table"] === sourcePath);
  const target = parseTablePath(route?.["sink-table"]);
  return target?.table || "";
}

// Saved PostgreSQL jobs can span schemas. Only new selections use the configured namespace.
export function databaseScope(pattern: string) {
  if (!pattern.endsWith(ALL_TABLES)) return undefined;
  const prefix = pattern.slice(0, -ALL_TABLES.length);
  const legacy = prefix.endsWith(ALL_TABLES);
  const namespace = legacy ? prefix.slice(0, -ALL_TABLES.length) : prefix;
  const match = /^([A-Za-z0-9_$-]+)(?:\.([A-Za-z0-9_-]+))?$/.exec(namespace);
  if (!match || (legacy && match[2])) return undefined;
  return { database: match[1], schema: match[2], legacy, namespace };
}

export function pipelineDatabaseRoute(
  definition: PipelineDefinition,
  schemaPath = builtinSink(definition.sink.type)?.schemaPath ?? true,
) {
  const { source, route } = definition;
  const scope = databaseScope(source.tables);
  if (!scope || route.length !== 1 || !route[0]) return undefined;
  const rule = route[0];
  const target = rule["sink-table"];
  if (scope.legacy) {
    if (
      rule["source-table"] !== scope.database + ".(.*).(.*)" ||
      rule["replace-symbol"] !== undefined
    )
      return undefined;
    const match = /^([A-Za-z0-9_$-]+)([_.])\$1\.\$2$/.exec(target);
    if (!match || (match[2] === "." && !schemaPath)) return undefined;
    return { sourceDatabase: scope.database, targetDatabase: match[1], schemaAware: true };
  }
  if (rule["source-table"] !== source.tables || rule["replace-symbol"] !== "<>") return undefined;
  const match = /^([A-Za-z0-9_$-]+)(?:\.([A-Za-z0-9_$-]+))?\.<>$/.exec(target);
  if (!match || (match[2] && !schemaPath)) return undefined;
  return { sourceDatabase: scope.database, targetDatabase: match[1] };
}

export function setPipelineDatabaseScope(
  definition: PipelineDefinition,
  source: SyncEndpoint,
  sink?: SyncEndpoint,
): PipelineDefinition {
  const namespace = endpointNamespace(source);
  if (!namespace) throw new Error("请先在来源数据源中配置数据库和 Schema");
  const pattern = namespace + ALL_TABLES;
  if (!databaseScope(pattern)) throw new Error("来源数据库或 Schema 名称不支持整库同步");
  const next = structuredClone(definition);
  next.source.tables = pattern;
  delete next.source["tables.exclude"];
  delete next.source["scan.incremental.snapshot.chunk.key-column"];
  delete next.transform;
  next.route = [
    {
      "source-table": pattern,
      "sink-table": targetPath(sink, "<>"),
      "replace-symbol": "<>",
    },
  ];
  return next;
}

export function databaseExcludedTablePaths(definition: PipelineDefinition): string[] {
  const value = definition.source["tables.exclude"];
  if (typeof value !== "string") return [];
  return Array.from(
    new Set(
      value
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean),
    ),
  );
}

export function validateExclusions(
  pattern: string,
  connector: string | SourceConnector,
  paths: string[],
) {
  const scope = databaseScope(pattern);
  const profile = typeof connector === "string" ? sourceProfile(connector) : connector;
  if (!scope || !profile.excludeTables) throw new Error("排除表仅支持实时整库同步");
  if (
    new Set(paths).size !== paths.length ||
    paths.some(
      (path) =>
        !sourceTablePathForConnector(path, profile) || !path.startsWith(scope.namespace + "."),
    )
  )
    throw new Error("排除表必须是当前同步范围内不重复的表");
}

export function setPipelineDatabaseExcludedTables(
  definition: PipelineDefinition,
  tablePaths: string[],
  profile?: SourceConnector,
): PipelineDefinition {
  const next = structuredClone(definition);
  const paths = Array.from(new Set(tablePaths.map((item) => item.trim()).filter(Boolean)));
  validateExclusions(next.source.tables, profile ?? next.source.type, paths);
  if (paths.length) {
    next.source["tables.exclude"] = paths.join(",");
  } else {
    delete next.source["tables.exclude"];
  }
  return next;
}

function targetPath(sink: SyncEndpoint | undefined, table: string): string {
  const namespace = endpointNamespace(sink);
  return namespace && table ? namespace + "." + table : "";
}

export function setPipelineDatabaseTables(
  definition: PipelineDefinition,
  tables: PipelineTable[],
  sink?: SyncEndpoint,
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
    return { "source-table": path, "sink-table": targetPath(sink, targetTable) };
  });
  delete next.source["scan.incremental.snapshot.chunk.key-column"];
  delete next.transform;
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
  sink?: SyncEndpoint,
): PipelineDefinition {
  const next = structuredClone(definition);
  const existingRoutes = new Map(
    next.route.map((route) => [String(route["source-table"] || ""), route]),
  );
  const paths = Array.from(new Set([...sourcePaths(next), ...tables.map(tablePath)]));

  next.source.tables = paths.join(",");
  delete next.source["tables.exclude"];
  next.route = paths.map((path) => {
    const existing = existingRoutes.get(path);
    if (existing) return existing;
    const source = parseTablePath(path)!;
    return { "source-table": path, "sink-table": targetPath(sink, source.table) };
  });
  return next;
}

export function setPipelineSinkDatabase(
  definition: PipelineDefinition,
  sink: SyncEndpoint,
): PipelineDefinition {
  const next = structuredClone(definition);
  const scope = databaseScope(next.source.tables);
  for (const route of next.route) {
    if (scope?.legacy) {
      const suffix = route["sink-table"].endsWith("_$1.$2") ? "_$1.$2" : ".$1.$2";
      route["sink-table"] = sink.database ? sink.database + suffix : "";
      continue;
    }
    const table = scope
      ? "<>"
      : parseTablePath(route["sink-table"])?.table ||
        parseTablePath(route["source-table"])?.table ||
        "";
    route["sink-table"] = targetPath(sink, table);
  }
  return next;
}

export function setPipelineTargetTableName(
  definition: PipelineDefinition,
  source: PipelineTable,
  sink: SyncEndpoint | undefined,
  table: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  const sourcePath = tablePath(source);
  const route = next.route.find((item) => item["source-table"] === sourcePath);
  if (!route) throw new Error("来源表映射不存在");
  const targetTable = table.trim();
  const previous = parseTablePath(route["sink-table"]);
  route["sink-table"] =
    previous && targetTable
      ? [previous.database, previous.schema, targetTable].filter(Boolean).join(".")
      : targetPath(sink, targetTable);
  return next;
}
