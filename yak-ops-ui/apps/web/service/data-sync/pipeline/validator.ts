import type { DataSyncSchemaChangeBehavior, DataSyncSchemaChangeEvent } from "../types";
import type { PipelineDefinition } from "./types";
import { object } from "./types.ts";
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

export function assertReadableDefinition(value: unknown): asserts value is PipelineDefinition {
  if (
    !object(value) ||
    !object(value.source) ||
    !object(value.sink) ||
    !object(value.pipeline) ||
    !Array.isArray(value.route) ||
    !value.route.every(
      (item) =>
        object(item) &&
        typeof item["source-table"] === "string" &&
        typeof item["sink-table"] === "string",
    ) ||
    typeof value.source.tables !== "string" ||
    typeof value.source.type !== "string" ||
    typeof value.sink.type !== "string" ||
    typeof value.source["datasource-id"] !== "string" ||
    typeof value.sink["datasource-id"] !== "string" ||
    (value.transform !== undefined &&
      (!Array.isArray(value.transform) || !value.transform.every(object)))
  ) {
    throw new Error("无效的 Pipeline 配置结构");
  }
  rejectCredentials(value);
}
