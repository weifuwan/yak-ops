import type { SourceConnector } from "../types";

export const postgresSource = {
  type: "postgres",
  dbTypes: ["POSTGRESQL"],
  label: "PostgreSQL CDC",
  mode: "REALTIME",
  schema: "required",
  schemaEvolution: true,
  excludeTables: true,
  chunkKeyColumn: false,
} as const satisfies SourceConnector;
