import { builtinSource } from "../connectors/registry.ts";
import type { DataSyncScope, DataSyncStep, DataSyncType } from "../types";
import type { PipelineDefinition } from "./types";
import { databaseScope, sourcePaths } from "./route.ts";

export function isOfflineSourceDefinition(definition: PipelineDefinition): boolean {
  const profile = builtinSource(definition.source.type);
  if (profile) return profile.mode === "OFFLINE";
  return (
    definition.pipeline["execution.runtime-mode"] === "BATCH" &&
    definition.source["scan.startup.mode"] === undefined
  );
}

export function pipelineSteps(definition: PipelineDefinition): DataSyncStep[] {
  if (isOfflineSourceDefinition(definition)) return ["SCHEMA", "FULL"];
  const mode = definition.source["scan.startup.mode"];
  if (mode === "snapshot") return ["SCHEMA", "FULL"];
  if (mode === "latest-offset") return ["SCHEMA", "INCREMENTAL"];
  if (mode === "initial") return ["SCHEMA", "FULL", "INCREMENTAL"];
  throw new Error("不支持的 CDC 启动模式");
}

export function pipelineSyncType(definition: PipelineDefinition): DataSyncType {
  return definition.pipeline["execution.runtime-mode"] === "STREAMING" ? "REALTIME" : "OFFLINE";
}

export function pipelineScope(
  definition: PipelineDefinition,
  explicitScope?: DataSyncScope,
): DataSyncScope {
  if (explicitScope) return explicitScope;
  const paths = sourcePaths(definition);
  if (paths.length === 1 && databaseScope(paths[0])) return "DATABASE";
  return paths.length <= 1 ? "SINGLE_TABLE" : "MULTI_TABLE";
}
