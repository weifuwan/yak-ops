import { builtinSource } from "../connectors/registry.ts";
import type { DataSyncScope, DataSyncStep, DataSyncType } from "../types";
import type { PipelineDefinition } from "./types";
import { databaseScope, sourcePaths } from "./route.ts";

export function executionSyncType(executeType: unknown): DataSyncType {
  switch (executeType) {
    case "BATCH":
      return "OFFLINE";
    case "STREAM":
      return "REALTIME";
    default:
      throw new Error("无法识别任务执行类型");
  }
}

export function isOfflineSourceDefinition(definition: PipelineDefinition): boolean {
  const profile = builtinSource(definition.source.type);
  if (profile) return profile.mode === "OFFLINE";
  return (
    pipelineSyncType(definition) === "OFFLINE" &&
    definition.source["scan.startup.mode"] === undefined
  );
}

export function pipelineSteps(definition: PipelineDefinition): DataSyncStep[] {
  if (isOfflineSourceDefinition(definition)) return ["SCHEMA", "FULL"];
  const startup = definition.source["scan.startup.mode"];
  if (typeof startup !== "string") throw new Error("缺少 CDC 启动模式");
  const mode = startup.toLowerCase();
  if (mode === "snapshot") return ["SCHEMA", "FULL"];
  if (mode === "latest-offset") return ["SCHEMA", "INCREMENTAL"];
  if (mode === "initial") return ["SCHEMA", "FULL", "INCREMENTAL"];
  throw new Error("不支持的 CDC 启动模式");
}

export function pipelineSyncType(definition: PipelineDefinition): DataSyncType {
  const mode = definition.pipeline["execution.runtime-mode"];
  if (mode === undefined) return "REALTIME";
  switch (typeof mode === "string" && mode.trim().toUpperCase()) {
    case "BATCH":
      return "OFFLINE";
    case "STREAMING":
      return "REALTIME";
    default:
      throw new Error("无法识别 Pipeline 运行模式");
  }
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
