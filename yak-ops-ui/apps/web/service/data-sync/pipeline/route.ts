import type { SourceConnector } from "../connectors/types";
import { sourceProfile, builtinSink } from "../connectors/registry.ts";
import type { PipelineDefinition, PipelineTable, PipelineTableMapping } from "./types";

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
