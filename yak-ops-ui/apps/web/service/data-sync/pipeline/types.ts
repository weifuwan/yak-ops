import type { DataSyncPipelineDefinition } from "../types";

export type PipelineDefinition = DataSyncPipelineDefinition;
export type PipelineEndpoint = "source" | "sink";
export type PipelineStartupMode = "initial" | "snapshot" | "latest-offset";

export type { SourceType as PipelineSourceConnector, SinkType as PipelineSinkConnector } from "../connectors/registry";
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

export function object(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}
