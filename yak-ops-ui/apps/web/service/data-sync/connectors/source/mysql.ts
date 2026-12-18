import type { SourceConnector } from "../types";

export const mysqlSource = {
  type: "mysql",
  dbTypes: ["MYSQL"],
  label: "MySQL CDC",
  mode: "REALTIME",
  schema: "none",
  schemaEvolution: true,
  excludeTables: true,
  chunkKeyColumn: true,
} as const satisfies SourceConnector;
