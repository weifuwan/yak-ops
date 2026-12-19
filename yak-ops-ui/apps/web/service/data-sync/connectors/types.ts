import type { DataSyncType } from "../types";

interface Connector {
  type: string;
  dbTypes: readonly string[];
  schemaTypes?: readonly string[];
  databaseLabel?: string;
}

export interface SourceConnector extends Connector {
  label: string;
  mode: DataSyncType;
  schema: "required" | "optional" | "none";
  chunkKeyColumn: boolean;
  schemaEvolution: boolean;
  excludeTables: boolean;
  defaults?: Record<string, unknown>;
}

export interface SinkConnector extends Connector {
  schemaPath: boolean;
}
