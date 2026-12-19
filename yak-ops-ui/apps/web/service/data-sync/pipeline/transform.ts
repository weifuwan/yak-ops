import type { PipelineDefinition, PipelineTable, PipelineTransformKey } from "./types";
import { tablePath } from "./route.ts";

export function transformValue(
  definition: PipelineDefinition,
  source: PipelineTable,
  key: PipelineTransformKey,
): string {
  const sourcePath = tablePath(source);
  const transform = definition.transform?.find((item) => item["source-table"] === sourcePath);
  const value = transform?.[key];
  return typeof value === "string" ? value : "";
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

export function chunkKeyColumn(definition: PipelineDefinition, source: PipelineTable): string {
  return chunkKeyColumns(definition).get(tablePath(source)) || "";
}
