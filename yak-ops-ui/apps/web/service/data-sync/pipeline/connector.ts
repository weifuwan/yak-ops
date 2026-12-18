import {
  sourceConnectorForDataSourceType,
  sinkConnectorForDataSourceType,
  sourceProfile,
} from "../connectors/registry.ts";
import type { PipelineDefinition, PipelineEndpoint, PipelineSinkConnector } from "./types";

export { endpointNamespace, type SyncEndpoint } from "../connectors/catalog.ts";
export { sourceConnectorForDataSourceType, sinkConnectorForDataSourceType };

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
    if (dbType) {
      next.source.type = sourceConnectorForDataSourceType(dbType, sourceProfile(next.source.type).mode);
    }
    next.source.tables = "";
    delete next.source["scan.incremental.snapshot.chunk.key-column"];
    next.route = [];
    delete next.transform;
  } else {
    next.sink["datasource-id"] = id;
    if (dbType) next.sink.type = sinkConnectorForDataSourceType(dbType);
  }
  return next;
}
