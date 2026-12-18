import type { DataSyncParameters, DataSyncScope } from "../types";
import type { PipelineDefinition } from "./types";
import { object } from "./types.ts";
import { isOfflineSourceDefinition, withDefaultCheckpointConfig } from "./builder.ts";
import { validatePipelineDefinition } from "./validator.ts";

/** Removes CDC-only settings from legacy JDBC task definitions. */
export function normalizePipelineDefinition(
  definition: PipelineDefinition,
): PipelineDefinition {
  const next = structuredClone(definition);
  if (isOfflineSourceDefinition(next)) {
    delete next.pipeline["schema.change.behavior"];
    delete next.sink["exclude.schema.changes"];
  }
  return next;
}

export function readPipelineDefinition(parameters: unknown): PipelineDefinition {
  if (!object(parameters) || !object(parameters.definition)) {
    throw new Error("缺少 Flink CDC Pipeline definition");
  }
  const definition = normalizePipelineDefinition(
    parameters.definition as unknown as PipelineDefinition,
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
