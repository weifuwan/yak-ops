import type { PipelineDefinition, PipelineTable, PipelineTransformKey } from "./types";
import { tablePath } from "./route.ts";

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
