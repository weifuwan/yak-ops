import { toBackendType } from "../../datasource/adapter.ts";
import type { DataSourceRecord } from "../../datasource/types";

export type SyncEndpoint = Pick<DataSourceRecord, "database" | "schema" | "dbType">;

// Catalog layout belongs to the database, independent of direction or sync mode.
export function usesSchema(dbType?: string) {
  return toBackendType(dbType ?? "") === "POSTGRESQL";
}

export function endpointNamespace(endpoint?: SyncEndpoint): string {
  if (!endpoint?.database) return "";
  if (!usesSchema(endpoint.dbType)) return endpoint.database;
  const schema = endpoint.schema?.trim();
  return schema ? endpoint.database + "." + schema : "";
}
