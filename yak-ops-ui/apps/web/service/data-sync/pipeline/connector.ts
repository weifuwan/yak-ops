import { toBackendType } from "../../datasource/adapter.ts";
import type { DataSourceRecord } from "../../datasource/types";
import type { PipelineDefinition, PipelineEndpoint, PipelineSourceConnector, PipelineSinkConnector } from "./types";

export type SyncEndpoint = Pick<DataSourceRecord, "database" | "schema" | "dbType">;

export function endpointNamespace(endpoint?: SyncEndpoint): string {
  if (!endpoint?.database) return "";
  if (toBackendType(endpoint.dbType ?? "") !== "POSTGRESQL") return endpoint.database;
  const schema = endpoint.schema?.trim();
  return schema ? endpoint.database + "." + schema : "";
}

const SOURCE_CONNECTORS: Readonly<Record<string, PipelineSourceConnector>> = {
  MYSQL: "mysql",
  POSTGRESQL: "postgres",
  OCEANBASE: "oceanbase",
};

const SINK_CONNECTORS: Readonly<Record<string, PipelineSinkConnector>> = {
  DORIS: "doris",
};

export function sourceConnectorForDataSourceType(dbType?: string): PipelineSourceConnector {
  return SOURCE_CONNECTORS[toBackendType(dbType ?? "")] ?? "jdbc";
}

export function sinkConnectorForDataSourceType(dbType?: string): PipelineSinkConnector {
  return SINK_CONNECTORS[toBackendType(dbType ?? "")] ?? "jdbc";
}

export function setPipelineSinkConnector(
  definition: PipelineDefinition,
  connector: PipelineSinkConnector,
): PipelineDefinition {
  const next = structuredClone(definition);
  next.sink.type = connector;
  return next;
}

export function setPipelineDatasource(
  definition: PipelineDefinition,
  side: PipelineEndpoint,
  id: string,
  dbType?: string,
): PipelineDefinition {
  const next = structuredClone(definition);
  if (side === "source") {
    next.source["datasource-id"] = id;
    delete next.source["tables.exclude"];
    if (next.source.type !== "jdbc") next.source.type = sourceConnectorForDataSourceType(dbType);
    next.source.tables = "";
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
    next.route = [];
    delete next.transform;
  } else {
    next.sink["datasource-id"] = id;
    next.sink.type = sinkConnectorForDataSourceType(dbType);
  }
  return next;
}
