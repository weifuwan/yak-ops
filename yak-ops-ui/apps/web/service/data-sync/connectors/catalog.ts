import { toBackendType } from "../../datasource/adapter.ts";
import type { DataSourceRecord } from "../../datasource/types";

export type SyncEndpoint = Pick<DataSourceRecord, "database" | "schema" | "dbType">;

export function usesSchema(dbType?: string, schemaTypes?: readonly string[]) {
  if (!dbType || !schemaTypes) return false;
  return schemaTypes.includes(toBackendType(dbType));
}

export function endpointNamespace(endpoint?: SyncEndpoint): string {
  if (!endpoint?.database) return "";
  const schema = endpoint.schema?.trim();
  if (schema) return endpoint.database + "." + schema;
  return endpoint.database;
}
