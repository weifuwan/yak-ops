import type { PipelineDefinition } from "./types";
import { object } from "./types.ts";
import { isOfflineSourceDefinition, pipelineSteps } from "./builder.ts";
import { assertReadableDefinition } from "./validator.ts";

/** Removes CDC-only settings from legacy JDBC task definitions. */
export function normalizePipelineDefinition(definition: PipelineDefinition): PipelineDefinition {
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
  assertReadableDefinition(parameters.definition);
  const definition = normalizePipelineDefinition(parameters.definition);
  const rawScope = parameters.scope;
  const validScopes = ["SINGLE_TABLE", "MULTI_TABLE", "DATABASE"];
  if (rawScope !== undefined && !validScopes.includes(String(rawScope))) {
    throw new Error("同步范围配置无效");
  }

  pipelineSteps(definition);
  return definition;
}
